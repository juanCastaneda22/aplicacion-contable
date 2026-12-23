package com.personalfinance.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import com.getcapacitor.BridgeActivity
import com.personalfinance.bridge.FinanceBridgePlugin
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
        handleNotificationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val eventId = intent?.getStringExtra(AssistedNotificationManager.EXTRA_PENDING_EVENT_ID)
            ?.takeIf { it.isNotBlank() } ?: return
        FinanceBridgePlugin.dispatchOpenPendingEvent(eventId)
    }
}
