package com.personalfinance.app

import android.content.Intent
import android.os.Bundle
import com.getcapacitor.BridgeActivity
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.notifications.AssistedNotificationManager

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(FinanceBridgePlugin::class.java)
        super.onCreate(savedInstanceState)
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
