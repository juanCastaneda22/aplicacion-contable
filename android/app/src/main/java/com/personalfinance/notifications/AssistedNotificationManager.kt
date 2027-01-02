package com.personalfinance.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.personalfinance.app.MainActivity
import com.personalfinance.app.R
import com.personalfinance.repositories.PendingNotificationEventView
import java.text.NumberFormat
import java.util.Locale

/**
 * Posts privacy-preserving assisted notifications with either:
 * 1) One-tap confirmation ("Aceptar y registrar", "Editar", "Descartar") for complete
 *    incoming movements from Nequi/Nu requiring confirmation.
 * 2) Inline [RemoteInput] ("Registrar") when the amount is missing.
 * 3) Review prompt ("Editar", "Descartar") when account or direction is ambiguous.
 *
 * Security invariants:
 * - Protects financial data on lockscreen via VISIBILITY_PRIVATE + generic publicVersion.
 * - Requires device unlock (.setAuthenticationRequired(true)) for all actions.
 * - Never includes OTPs, credentials, or full account numbers.
 * - Respects Android 13+ POST_NOTIFICATIONS runtime permission.
 */
object AssistedNotificationManager {
    const val CHANNEL_ID = "personal_finance_assisted_movements"
    const val AUTO_CONFIRM_CHANNEL_ID = "personal_finance_auto_confirmed_movements"
    const val KEY_AMOUNT_INPUT = "key_assisted_amount_cop"
    const val ACTION_REGISTER_AMOUNT = "com.personalfinance.action.REGISTER_ASSISTED_AMOUNT"
    const val ACTION_ACCEPT_EVENT = "com.personalfinance.action.ACCEPT_PENDING_EVENT"
    const val ACTION_DISMISS_EVENT = "com.personalfinance.action.DISMISS_PENDING_EVENT"
    const val ACTION_UNDO_AUTO_TRANSACTION = "com.personalfinance.action.UNDO_AUTO_TRANSACTION"
    const val EXTRA_PENDING_EVENT_ID = "extra_pending_event_id"
    const val EXTRA_TRANSACTION_ID = "extra_transaction_id"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"

    fun hasPostNotificationsPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Registro asistido de movimientos",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Solicita confirmación o datos faltantes de movimientos bancarios detectados"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    fun showPendingEventNotification(
        context: Context,
        event: PendingNotificationEventView,
        errorHint: String? = null,
    ): Boolean {
        if (!hasPostNotificationsPermission(context)) return false
        ensureChannel(context)

        val isOutflow = event.detectedDirection == "DEBIT"
        val isInflow = event.detectedDirection == "CREDIT"
        val isSms = event.packageName.equals("SMS", ignoreCase = true)
        val missingAmount = event.missingFields.contains("AMOUNT")
        val missingAccount = event.missingFields.contains("ACCOUNT")
        val missingDirection = event.missingFields.contains("DIRECTION")
        val isReadyToConfirm = event.missingFields.isEmpty() && event.detectedAmountMinor != null

        val title = when {
            isInflow && isReadyToConfirm && event.isPossibleSelfTransfer ->
                "Posible transferencia recibida en ${event.bankName}"
            isInflow && isReadyToConfirm ->
                if (isSms) "Dinero recibido en ${event.bankName} (SMS)" else "Dinero recibido en ${event.bankName}"
            isOutflow && isReadyToConfirm && isSms ->
                "Movimiento en ${event.bankName} (SMS)"
            isOutflow -> "Salida de dinero detectada"
            isInflow -> "Entrada de dinero detectada"
            else -> "Movimiento pendiente en ${event.bankName}"
        }

        val body = errorHint ?: if (isReadyToConfirm) {
            buildReadyToConfirmSummary(event)
        } else {
            buildMissingPrompt(
                bankName = event.bankName,
                isOutflow = isOutflow,
                isInflow = isInflow,
                missingAmount = missingAmount,
                missingAccount = missingAccount,
                missingDirection = missingDirection,
            )
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_EVENT_ID, event.id)
        }
        val editPendingIntent = PendingIntent.getActivity(
            context,
            event.notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Generic lockscreen version: hides bank name, sender, amount, and movement details.
        val publicNotification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Personal Finance")
            .setContentText("Tienes un movimiento pendiente por confirmar.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(editPendingIntent)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)

        if (isReadyToConfirm) {
            // Action 1: Aceptar y registrar (one-tap broadcast, requires unlock)
            val acceptIntent = Intent(context, AssistedMovementReplyReceiver::class.java).apply {
                action = ACTION_ACCEPT_EVENT
                putExtra(EXTRA_PENDING_EVENT_ID, event.id)
                putExtra(EXTRA_NOTIFICATION_ID, event.notificationId)
            }
            val acceptPendingIntent = PendingIntent.getBroadcast(
                context,
                event.notificationId + 1,
                acceptIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_input_add,
                    "Aceptar y registrar",
                    acceptPendingIntent,
                )
                    .setAuthenticationRequired(true)
                    .build(),
            )

            // Action 2: Editar (opens pre-filled form inside app, requires unlock)
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_edit,
                    "Editar",
                    editPendingIntent,
                )
                    .setAuthenticationRequired(true)
                    .build(),
            )

            // Action 3: Descartar (marks event DISMISSED without altering balances, requires unlock)
            builder.addAction(
                buildDismissAction(context, event),
            )
        } else if (missingAmount) {
            // Keep existing RemoteInput flow when amount is missing
            val fieldLabel = when {
                isOutflow -> "Valor enviado"
                isInflow -> "Valor recibido"
                else -> "Valor en COP"
            }
            val remoteInput = RemoteInput.Builder(KEY_AMOUNT_INPUT)
                .setLabel(fieldLabel)
                .build()

            val replyIntent = Intent(context, AssistedMovementReplyReceiver::class.java).apply {
                action = ACTION_REGISTER_AMOUNT
                putExtra(EXTRA_PENDING_EVENT_ID, event.id)
                putExtra(EXTRA_NOTIFICATION_ID, event.notificationId)
            }
            val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val replyPendingIntent = PendingIntent.getBroadcast(
                context,
                event.notificationId,
                replyIntent,
                replyFlags,
            )

            val action = NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_send,
                "Ingresar valor",
                replyPendingIntent,
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(false)
                .setAuthenticationRequired(true)
                .build()

            builder.addAction(action)
        } else {
            // Ambiguous account or direction: force review inside app (no direct confirm)
            builder.addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_edit,
                    "Editar",
                    editPendingIntent,
                )
                    .setAuthenticationRequired(true)
                    .build(),
            )
            builder.addAction(buildDismissAction(context, event))
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(event.notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    /**
     * Posts a discrete informational notification after a clear movement has been
     * auto-confirmed into Room/SQLCipher. Includes a one-tap "Deshacer" action
     * (protected by device unlock) so the user can revert any unwanted registration.
     */
    fun showAutoConfirmedNotification(
        context: Context,
        event: PendingNotificationEventView,
        transactionId: String,
    ): Boolean {
        if (!hasPostNotificationsPermission(context)) return false
        ensureAutoConfirmChannel(context)

        val isOutflow = event.detectedDirection == "DEBIT"
        val title = if (isOutflow) {
            "Gasto registrado automáticamente"
        } else {
            "Ingreso registrado automáticamente"
        }
        val amountStr = event.detectedAmountMinor?.let { formatCopMinor(it) }.orEmpty()
        val body = buildString {
            append(event.bankName)
            if (amountStr.isNotBlank()) append(" · ").append(amountStr)
            if (event.redactedSummary.isNotBlank()) {
                append('\n')
                append(event.redactedSummary.take(80))
            }
        }

        val publicNotification = NotificationCompat.Builder(context, AUTO_CONFIRM_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Personal Finance")
            .setContentText("Se registró un movimiento automáticamente.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            event.notificationId + 10,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val undoIntent = Intent(context, AssistedMovementReplyReceiver::class.java).apply {
            action = ACTION_UNDO_AUTO_TRANSACTION
            putExtra(EXTRA_TRANSACTION_ID, transactionId)
            putExtra(EXTRA_NOTIFICATION_ID, event.notificationId)
        }
        val undoPendingIntent = PendingIntent.getBroadcast(
            context,
            event.notificationId + 11,
            undoIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, AUTO_CONFIRM_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_revert,
                    "Deshacer",
                    undoPendingIntent,
                )
                    .setAuthenticationRequired(true)
                    .build(),
            )
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(event.notificationId, notification)
            true
        }.getOrDefault(false)
    }

    private fun ensureAutoConfirmChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(AUTO_CONFIRM_CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            AUTO_CONFIRM_CHANNEL_ID,
            "Movimientos registrados automáticamente",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notificaciones informativas con botón Deshacer cuando un movimiento claro se registra solo"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildDismissAction(
        context: Context,
        event: PendingNotificationEventView,
    ): NotificationCompat.Action {
        val dismissIntent = Intent(context, AssistedMovementReplyReceiver::class.java).apply {
            action = ACTION_DISMISS_EVENT
            putExtra(EXTRA_PENDING_EVENT_ID, event.id)
            putExtra(EXTRA_NOTIFICATION_ID, event.notificationId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            event.notificationId + 2,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Descartar",
            dismissPendingIntent,
        )
            .setAuthenticationRequired(true)
            .build()
    }

    private fun buildReadyToConfirmSummary(event: PendingNotificationEventView): String = buildString {
        val amount = event.detectedAmountMinor ?: 0L
        append("Monto: ")
        append(formatCopMinor(amount))
        if (!event.senderName.isNullOrBlank()) {
            append("\nRemitente: ")
            append(event.senderName)
        }
        append("\nTipo: ")
        append(
            when {
                event.isPossibleSelfTransfer -> "Posible transferencia propia"
                event.detectedType == "REFUND" -> "Devolución"
                event.detectedType == "TRANSFER" -> "Transferencia"
                event.detectedDirection == "DEBIT" -> "Gasto / Salida"
                else -> "Ingreso"
            },
        )
        if (!event.reference.isNullOrBlank()) {
            append("\nRef: ")
            append(event.reference)
        }
        if (event.packageName.equals("SMS", ignoreCase = true) && event.redactedSummary.isNotBlank()) {
            append("\n")
            append(event.redactedSummary.take(80))
        }
        if (event.isPossibleSelfTransfer) {
            append("\nRevisa si corresponde a un movimiento entre tus cuentas.")
        }
    }

    private fun buildMissingPrompt(
        bankName: String,
        isOutflow: Boolean,
        isInflow: Boolean,
        missingAmount: Boolean,
        missingAccount: Boolean,
        missingDirection: Boolean,
    ): String = when {
        missingAmount && isOutflow && !missingAccount ->
            "¿Cuánto dinero enviaste desde $bankName?"
        missingAmount && isInflow && !missingAccount ->
            "¿Cuánto dinero recibiste en $bankName?"
        missingAmount && missingAccount && isOutflow ->
            "¿Cuánto dinero enviaste desde $bankName? Luego selecciona la cuenta en la app."
        missingAmount && missingAccount && isInflow ->
            "¿Cuánto dinero recibiste en $bankName? Luego selecciona la cuenta en la app."
        missingAmount && missingDirection ->
            "Ingresa el valor en $bankName y luego indica en la app si fue ingreso o gasto."
        missingAccount && !missingDirection ->
            "Falta seleccionar la cuenta de $bankName para registrar este movimiento."
        missingDirection && !missingAccount ->
            "Falta indicar si el movimiento de $bankName fue ingreso o gasto."
        else ->
            "Falta completar los datos del movimiento detectado en $bankName."
    }

    internal fun formatCopMinor(amountMinor: Long): String {
        val hasCents = (amountMinor % 100L) != 0L
        val format = NumberFormat.getCurrencyInstance(Locale("es", "CO")).apply {
            minimumFractionDigits = if (hasCents) 2 else 0
            maximumFractionDigits = if (hasCents) 2 else 0
        }
        return format.format(amountMinor / 100.0)
    }
}
