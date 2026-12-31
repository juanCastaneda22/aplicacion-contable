package com.personalfinance.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import com.getcapacitor.BridgeActivity
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.integrations.receipt.ReceiptOcrProcessor
import com.personalfinance.notifications.AssistedNotificationManager

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(FinanceBridgePlugin::class.java)
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val handled = FinanceBridgePlugin.dispatchBackPressed()
                    if (!handled) {
                        moveTaskToBack(true)
                    }
                }
            },
        )
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_INTENT_HANDLED, false)) return

        val eventId = intent.getStringExtra(AssistedNotificationManager.EXTRA_PENDING_EVENT_ID)
            ?.takeIf { it.isNotBlank() }
        if (eventId != null) {
            intent.putExtra(EXTRA_INTENT_HANDLED, true)
            FinanceBridgePlugin.dispatchOpenPendingEvent(eventId)
            return
        }

        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            intent.putExtra(EXTRA_INTENT_HANDLED, true)
            val imageUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (imageUri != null) {
                ReceiptOcrProcessor.processSharedImage(this, imageUri)
            }
        }
    }

    companion object {
        private const val EXTRA_INTENT_HANDLED = "com.personalfinance.extra.INTENT_HANDLED"
    }
}
