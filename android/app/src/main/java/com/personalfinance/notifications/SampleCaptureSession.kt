package com.personalfinance.notifications

import java.util.ArrayDeque
import java.util.UUID

data class ObfuscatedNotificationSample(
    val id: String,
    val packageName: String,
    val sourceType: String, // BANK_APP | SMS | WALLET | PENDING_REVIEW
    val bankHint: String?,
    val titleTemplate: String,
    val textTemplate: String,
    val subTextTemplate: String,
    val textLinesTemplates: List<String>,
    val isGroupSummary: Boolean,
    val capturedAtUtcMillis: Long,
    val classifiedAs: String? = null,
)

/**
 * Strictly in-memory session buffer for capturing obfuscated notification templates.
 * Off by default, bounded to [MAX_SAMPLES], cleared immediately when disabled,
 * and never persisted to disk, Room, SharedPreferences, logs, or network.
 */
object SampleCaptureSession {
    private const val MAX_SAMPLES = 20

    @Volatile
    private var enabled: Boolean = false
    private val samples = ArrayDeque<ObfuscatedNotificationSample>(MAX_SAMPLES)

    fun isEnabled(): Boolean = enabled

    @Synchronized
    fun setEnabled(value: Boolean) {
        enabled = value
        if (!value) {
            samples.clear()
        }
    }

    @Synchronized
    fun clear() {
        samples.clear()
    }

    @Synchronized
    fun snapshot(): List<ObfuscatedNotificationSample> = samples.toList()

    @Synchronized
    fun recordIfEnabled(
        raw: RawBankNotification,
        sourceType: String,
        bankHint: String?,
    ): ObfuscatedNotificationSample? {
        if (!enabled) return null
        if (raw.isGroupSummary) return null
        if (NotificationSampleObfuscator.isOtpOrSensitive(raw)) return null

        val sample = ObfuscatedNotificationSample(
            id = UUID.randomUUID().toString(),
            packageName = raw.packageName,
            sourceType = sourceType,
            bankHint = bankHint,
            titleTemplate = NotificationSampleObfuscator.obfuscate(raw.title),
            textTemplate = NotificationSampleObfuscator.obfuscate(raw.text),
            subTextTemplate = NotificationSampleObfuscator.obfuscate(raw.subText),
            textLinesTemplates = raw.textLines
                .map { NotificationSampleObfuscator.obfuscate(it) }
                .filter { it.isNotEmpty() },
            isGroupSummary = raw.isGroupSummary,
            capturedAtUtcMillis = raw.postedAtUtcMillis,
        )

        if (sample.titleTemplate.isEmpty() && sample.textTemplate.isEmpty() && sample.textLinesTemplates.isEmpty()) {
            return null
        }

        if (samples.size >= MAX_SAMPLES) {
            samples.removeLast()
        }
        samples.addFirst(sample)
        return sample
    }

    /**
     * Records an already-redacted summary from /pending after explicit user opt-in,
     * obfuscating it again and tagging it with the user-confirmed classification.
     * Never activates VERIFIED status and never persists raw sensitive text.
     */
    @Synchronized
    fun recordPendingCalibration(
        packageName: String,
        bankHint: String?,
        redactedSummary: String,
        classifiedAs: String,
        postedAtUtcMillis: Long,
    ): ObfuscatedNotificationSample? {
        val cleanTemplate = NotificationSampleObfuscator.obfuscate(redactedSummary)
        if (cleanTemplate.isEmpty()) return null
        val allowedClassifications = setOf("INCOME", "EXPENSE", "TRANSFER", "REFUND", "REJECTED")
        val normalizedClass = classifiedAs.uppercase().takeIf { it in allowedClassifications } ?: return null

        val sample = ObfuscatedNotificationSample(
            id = UUID.randomUUID().toString(),
            packageName = packageName.trim(),
            sourceType = "PENDING_REVIEW",
            bankHint = bankHint,
            titleTemplate = "",
            textTemplate = cleanTemplate,
            subTextTemplate = "",
            textLinesTemplates = emptyList(),
            isGroupSummary = false,
            capturedAtUtcMillis = postedAtUtcMillis,
            classifiedAs = normalizedClass,
        )
        if (samples.size >= MAX_SAMPLES) {
            samples.removeLast()
        }
        samples.addFirst(sample)
        return sample
    }
}
