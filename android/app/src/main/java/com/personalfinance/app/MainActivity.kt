package com.personalfinance.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.getcapacitor.BridgeActivity
import com.personalfinance.bridge.FinanceBridgePlugin
import com.personalfinance.integrations.receipt.ReceiptOcrProcessor
import com.personalfinance.notifications.AssistedNotificationManager

class MainActivity : BridgeActivity() {

    private var lastBackgroundedAtMillis: Long = 0L
    private var authPromptInFlight: Boolean = false
    private var unlockedForSession: Boolean = false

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

    override fun onResume() {
        super.onResume()
        enforceUiLockIfEnabled()
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundedAtMillis = System.currentTimeMillis()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun enforceUiLockIfEnabled() {
        val prefs = getSharedPreferences(FinanceBridgePlugin.SECURITY_PREFS_NAME, Context.MODE_PRIVATE)
        val lockEnabled = prefs.getBoolean(FinanceBridgePlugin.PREF_APP_LOCK_ENABLED, false)
        if (!lockEnabled) {
            unlockedForSession = true
            return
        }
        val graceSeconds = prefs.getInt(FinanceBridgePlugin.PREF_APP_LOCK_GRACE_SECONDS, 60).coerceAtLeast(0)
        val elapsedMillis = System.currentTimeMillis() - lastBackgroundedAtMillis
        if (unlockedForSession && (lastBackgroundedAtMillis == 0L || elapsedMillis < graceSeconds * 1000L)) {
            return
        }
        if (authPromptInFlight) return

        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        val biometricManager = BiometricManager.from(this)
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        val canAuth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS ||
                (keyguardManager?.isDeviceSecure == true)
        }
        if (!canAuth) {
            // Device has no biometric or credential configured; never lock the user out.
            unlockedForSession = true
            return
        }

        authPromptInFlight = true
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    authPromptInFlight = false
                    unlockedForSession = true
                    lastBackgroundedAtMillis = 0L
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    authPromptInFlight = false
                    unlockedForSession = false
                    moveTaskToBack(true)
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }
            },
        )
        val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Personal Finance")
            .setSubtitle("Confirma tu identidad para continuar")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            promptInfoBuilder.setAllowedAuthenticators(authenticators)
        } else {
            @Suppress("DEPRECATION")
            promptInfoBuilder.setDeviceCredentialAllowed(true)
        }
        prompt.authenticate(promptInfoBuilder.build())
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
