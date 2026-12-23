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

/**
 * Posts privacy-preserving assisted notifications with inline [RemoteInput]
 * so the user can enter missing movement amounts directly from the notification shade.
 *
 * Security invariants:
 * - Protects financial data on lockscreen via VISIBILITY_PRIVATE + generic publicVersion.
 * - Never includes OTPs, credentials, or full account numbers.
 * - Respects Android 13+ POST_NOTIFICATIONS runtime permission.
 */
object AssistedNotificationManager {
    const val CHANNEL_ID = "personal_finance_assisted_movements"
    const val KEY_AMOUNT_INPUT = "key_assisted_amount_cop"
    const val ACTION_REGISTER_AMOUNT = "com.personalfinance.action.REGISTER_ASSISTED_AMOUNT"
    const val EXTRA_PENDING_EVENT_ID = "extra_pending_event_id"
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
            description = "Solicita datos faltantes de movimientos bancarios detectados"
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
        val missingAmount = event.missingFields.contains("AMOUNT")
        val missingAccount = event.missingFields.contains("ACCOUNT")
        val missingDirection = event.missingFields.contains("DIRECTION")

        val title = when {
            isOutflow -> "Salida de dinero detectada"
            isInflow -> "Entrada de dinero detectada"
            else -> "Movimiento pendiente en ${event.bankName}"
        }

        val body = errorHint ?: buildMissingPrompt(
            bankName = event.bankName,
            isOutflow = isOutflow,
            isInflow = isInflow,
            missingAmount = missingAmount,
            missingAccount = missingAccount,
            missingDirection = missingDirection,
        )

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_EVENT_ID, event.id)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            event.notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        // Generic lockscreen version: hides bank name, amount, and movement details.
        val publicNotification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Personal Finance")
            .setContentText("Tienes un movimiento pendiente por completar.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(contentPendingIntent)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)

        if (missingAmount) {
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
                "Registrar",
                replyPendingIntent,
            )
                .addRemoteInput(remoteInput)
                .setAllowGeneratedReplies(false)
                .build()

            builder.addAction(action)
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(event.notificationId, builder.build())
            true
        }.getOrDefault(false)
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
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
}
