package com.personalfinance.ai

import android.content.Context

enum class LocalAiModelState {
    NOT_INSTALLED,
    DOWNLOADING,
    READY,
    ERROR,
}

data class LocalAiSettings(
    val aiEnabled: Boolean = false,
    val autoConfirmClearMovements: Boolean = false,
    val confidenceThreshold: Double = DEFAULT_CONFIDENCE_THRESHOLD,
    val wifiOnlyDownload: Boolean = true,
    val modelFilePath: String? = null,
    val modelSha256: String? = null,
    val modelFileSizeBytes: Long = 0L,
    val modelState: LocalAiModelState = LocalAiModelState.NOT_INSTALLED,
    val downloadProgress: Int = 0,
    val lastError: String? = null,
) {
    companion object {
        const val DEFAULT_CONFIDENCE_THRESHOLD = 0.85
        const val MIN_CONFIDENCE_THRESHOLD = 0.50
        const val MAX_CONFIDENCE_THRESHOLD = 0.99
        const val DEFAULT_MODEL_FILE_NAME = "Qwen3-1.7B-Q4_K_M.gguf"
        const val DEFAULT_MODEL_DOWNLOAD_URL =
            "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
        const val APPROX_MODEL_SIZE_MB = 1060
    }
}

/**
 * Local SharedPreferences store for on-device Qwen3-1.7B configuration.
 * Avoids any Room schema migration while keeping all state offline on-device.
 */
object LocalAiConfig {
    private const val PREFS_NAME = "personal_finance_prefs"
    private const val KEY_AI_ENABLED = "local_ai_enabled"
    private const val KEY_AUTO_CONFIRM_CLEAR = "local_ai_auto_confirm_clear"
    private const val KEY_CONFIDENCE_THRESHOLD = "local_ai_confidence_threshold"
    private const val KEY_WIFI_ONLY_DOWNLOAD = "local_ai_wifi_only_download"
    private const val KEY_MODEL_FILE_PATH = "local_ai_model_file_path"
    private const val KEY_MODEL_SHA256 = "local_ai_model_sha256"
    private const val KEY_MODEL_SIZE_BYTES = "local_ai_model_size_bytes"
    private const val KEY_MODEL_STATE = "local_ai_model_state"
    private const val KEY_DOWNLOAD_PROGRESS = "local_ai_download_progress"
    private const val KEY_LAST_ERROR = "local_ai_last_error"

    fun load(context: Context): LocalAiSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawState = prefs.getString(KEY_MODEL_STATE, LocalAiModelState.NOT_INSTALLED.name)
            ?: LocalAiModelState.NOT_INSTALLED.name
        val parsedState = runCatching { LocalAiModelState.valueOf(rawState) }
            .getOrDefault(LocalAiModelState.NOT_INSTALLED)
        val path = prefs.getString(KEY_MODEL_FILE_PATH, null)?.takeIf { it.isNotBlank() }
        val fileExists = path != null && java.io.File(path).let { it.exists() && it.length() > 0L }
        val effectiveState = if (parsedState == LocalAiModelState.READY && !fileExists) {
            LocalAiModelState.NOT_INSTALLED
        } else {
            parsedState
        }
        val thresholdBits = prefs.getLong(
            KEY_CONFIDENCE_THRESHOLD,
            java.lang.Double.doubleToRawLongBits(LocalAiSettings.DEFAULT_CONFIDENCE_THRESHOLD),
        )
        val threshold = java.lang.Double.longBitsToDouble(thresholdBits)
            .coerceIn(LocalAiSettings.MIN_CONFIDENCE_THRESHOLD, LocalAiSettings.MAX_CONFIDENCE_THRESHOLD)

        return LocalAiSettings(
            aiEnabled = prefs.getBoolean(KEY_AI_ENABLED, false),
            autoConfirmClearMovements = prefs.getBoolean(KEY_AUTO_CONFIRM_CLEAR, false),
            confidenceThreshold = threshold,
            wifiOnlyDownload = prefs.getBoolean(KEY_WIFI_ONLY_DOWNLOAD, true),
            modelFilePath = if (effectiveState == LocalAiModelState.READY || fileExists) path else null,
            modelSha256 = prefs.getString(KEY_MODEL_SHA256, null)?.takeIf { it.isNotBlank() },
            modelFileSizeBytes = if (fileExists) java.io.File(path!!).length() else prefs.getLong(KEY_MODEL_SIZE_BYTES, 0L),
            modelState = effectiveState,
            downloadProgress = prefs.getInt(KEY_DOWNLOAD_PROGRESS, 0).coerceIn(0, 100),
            lastError = prefs.getString(KEY_LAST_ERROR, null)?.takeIf { it.isNotBlank() },
        )
    }

    fun updateUserSettings(
        context: Context,
        aiEnabled: Boolean? = null,
        autoConfirmClearMovements: Boolean? = null,
        confidenceThreshold: Double? = null,
        wifiOnlyDownload: Boolean? = null,
    ): LocalAiSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        aiEnabled?.let { editor.putBoolean(KEY_AI_ENABLED, it) }
        autoConfirmClearMovements?.let { editor.putBoolean(KEY_AUTO_CONFIRM_CLEAR, it) }
        confidenceThreshold?.let {
            val clamped = it.coerceIn(
                LocalAiSettings.MIN_CONFIDENCE_THRESHOLD,
                LocalAiSettings.MAX_CONFIDENCE_THRESHOLD,
            )
            editor.putLong(KEY_CONFIDENCE_THRESHOLD, java.lang.Double.doubleToRawLongBits(clamped))
        }
        wifiOnlyDownload?.let { editor.putBoolean(KEY_WIFI_ONLY_DOWNLOAD, it) }
        editor.apply()
        return load(context)
    }

    fun updateModelStatus(
        context: Context,
        state: LocalAiModelState,
        modelFilePath: String? = null,
        modelSha256: String? = null,
        modelFileSizeBytes: Long? = null,
        downloadProgress: Int? = null,
        lastError: String? = null,
    ): LocalAiSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.putString(KEY_MODEL_STATE, state.name)
        if (modelFilePath != null) {
            editor.putString(KEY_MODEL_FILE_PATH, modelFilePath)
        } else if (state == LocalAiModelState.NOT_INSTALLED) {
            editor.remove(KEY_MODEL_FILE_PATH)
        }
        if (modelSha256 != null) {
            editor.putString(KEY_MODEL_SHA256, modelSha256)
        } else if (state == LocalAiModelState.NOT_INSTALLED) {
            editor.remove(KEY_MODEL_SHA256)
        }
        if (modelFileSizeBytes != null) {
            editor.putLong(KEY_MODEL_SIZE_BYTES, modelFileSizeBytes)
        } else if (state == LocalAiModelState.NOT_INSTALLED) {
            editor.remove(KEY_MODEL_SIZE_BYTES)
        }
        if (downloadProgress != null) {
            editor.putInt(KEY_DOWNLOAD_PROGRESS, downloadProgress.coerceIn(0, 100))
        }
        if (lastError != null) {
            editor.putString(KEY_LAST_ERROR, lastError)
        } else {
            editor.remove(KEY_LAST_ERROR)
        }
        if (state == LocalAiModelState.NOT_INSTALLED) {
            editor.putBoolean(KEY_AI_ENABLED, false)
        }
        editor.apply()
        return load(context)
    }

    fun isAiAnalysisReady(context: Context): Boolean {
        val s = load(context)
        return s.aiEnabled && s.modelState == LocalAiModelState.READY && !s.modelFilePath.isNullOrBlank()
    }

    fun isAutoConfirmEnabled(context: Context): Boolean {
        val s = load(context)
        return s.autoConfirmClearMovements
    }
}
