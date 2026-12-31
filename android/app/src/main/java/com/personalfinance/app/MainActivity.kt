package com.personalfinance.app

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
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
    private var lockOverlay: View? = null
    private var unlockButton: Button? = null
    private var coldStartSplashDone: Boolean = false
    private val splashHandler = Handler(Looper.getMainLooper())
    private var splashRunnable: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        registerPlugin(FinanceBridgePlugin::class.java)
        super.onCreate(savedInstanceState)
        attachPrivacyOverlay()
        showPrivacyOverlayImmediate()
        scheduleColdStartSplash()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (lockOverlay?.visibility == View.VISIBLE) {
                        moveTaskToBack(true)
                        return
                    }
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
        if (!coldStartSplashDone) {
            showPrivacyOverlayImmediate()
            return
        }
        enforceUiLockIfEnabled()
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundedAtMillis = System.currentTimeMillis()
        if (isLockEnabled()) {
            showPrivacyOverlayImmediate()
        }
    }

    override fun onDestroy() {
        splashRunnable?.let { splashHandler.removeCallbacks(it) }
        splashRunnable = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun attachPrivacyOverlay() {
        if (lockOverlay != null) return
        val contentRoot = findViewById<ViewGroup>(android.R.id.content) ?: return
        val overlay = LayoutInflater.from(this).inflate(R.layout.privacy_lock_overlay, contentRoot, false)
        val btn = overlay.findViewById<Button>(R.id.btn_unlock_biometric)
        btn?.setOnClickListener {
            splashRunnable?.let { splashHandler.removeCallbacks(it) }
            splashRunnable = null
            coldStartSplashDone = true
            triggerBiometricPrompt()
        }
        unlockButton = btn
        contentRoot.addView(
            overlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        lockOverlay = overlay
    }

    private fun scheduleColdStartSplash() {
        val lockEnabled = isLockEnabled()
        unlockButton?.visibility = if (lockEnabled) View.VISIBLE else View.GONE
        splashRunnable?.let { splashHandler.removeCallbacks(it) }
        val runnable = Runnable {
            coldStartSplashDone = true
            splashRunnable = null
            if (isFinishing || isDestroyed) return@Runnable
            if (isLockEnabled()) {
                enforceUiLockIfEnabled()
            } else {
                unlockedForSession = true
                hidePrivacyOverlay()
            }
        }
        splashRunnable = runnable
        splashHandler.postDelayed(runnable, COLD_START_SPLASH_MS)
    }

    private fun isLockEnabled(): Boolean {
        val prefs = getSharedPreferences(FinanceBridgePlugin.SECURITY_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(FinanceBridgePlugin.PREF_APP_LOCK_ENABLED, false)
    }

    private fun showPrivacyOverlayImmediate() {
        unlockButton?.visibility = if (isLockEnabled()) View.VISIBLE else View.GONE
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lockOverlay?.apply {
            animate().cancel()
            alpha = 1f
            visibility = View.VISIBLE
            bringToFront()
        }
    }

    private fun hidePrivacyOverlay() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val overlay = lockOverlay ?: return
        if (overlay.visibility != View.VISIBLE) return
        overlay.animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction {
                overlay.visibility = View.GONE
                overlay.alpha = 1f
            }
            .start()
    }

    private fun enforceUiLockIfEnabled() {
        val prefs = getSharedPreferences(FinanceBridgePlugin.SECURITY_PREFS_NAME, Context.MODE_PRIVATE)
        val lockEnabled = prefs.getBoolean(FinanceBridgePlugin.PREF_APP_LOCK_ENABLED, false)
        if (!lockEnabled) {
            unlockedForSession = true
            hidePrivacyOverlay()
            return
        }
        val graceSeconds = prefs.getInt(FinanceBridgePlugin.PREF_APP_LOCK_GRACE_SECONDS, 60).coerceAtLeast(0)
        val elapsedMillis = System.currentTimeMillis() - lastBackgroundedAtMillis
        if (unlockedForSession && (lastBackgroundedAtMillis == 0L || elapsedMillis < graceSeconds * 1000L)) {
            hidePrivacyOverlay()
            return
        }

        showPrivacyOverlayImmediate()
        if (authPromptInFlight) return
        triggerBiometricPrompt()
    }

    private fun triggerBiometricPrompt() {
        if (authPromptInFlight) return
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        }
        val biometricManager = BiometricManager.from(this)
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val canAuth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            biometricManager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS ||
                (keyguardManager?.isDeviceSecure == true)
        }
        if (!canAuth) {
            // Device has no biometric or credential configured; never lock the user out.
            unlockedForSession = true
            hidePrivacyOverlay()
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
                    hidePrivacyOverlay()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    authPromptInFlight = false
                    unlockedForSession = false
                    showPrivacyOverlayImmediate()
                    if (errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON
                    ) {
                        moveTaskToBack(true)
                    }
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
        private const val COLD_START_SPLASH_MS = 2000L
    }
}
