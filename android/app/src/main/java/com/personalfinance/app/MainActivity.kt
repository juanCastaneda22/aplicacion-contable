package com.personalfinance.app

import android.os.Bundle
import com.getcapacitor.BridgeActivity
import com.personalfinance.bridge.FinanceBridgePlugin

class MainActivity : BridgeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(FinanceBridgePlugin::class.java)
        super.onCreate(savedInstanceState)
    }
}
