package com.personalfinance.ai

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.personalfinance.bridge.FinanceBridgePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Manages optional download, local SAF import, SHA-256 verification, and removal
 * of the quantized Qwen3-1.7B-Q4_K_M.gguf model inside app-private storage.
 */
object ModelDownloadManager {
    private const val MODELS_DIR = "models"
    private const val WORK_NAME = "local_ai_model_download"
    private const val TAG = "ModelDownloadManager"

    fun modelsDir(context: Context): File =
        File(context.filesDir, MODELS_DIR).apply { if (!exists()) mkdirs() }

    fun defaultModelFile(context: Context): File =
        File(modelsDir(context), LocalAiSettings.DEFAULT_MODEL_FILE_NAME)

    fun enqueueDownload(context: Context, wifiOnly: Boolean = true) {
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresStorageNotLow(true)
            .build()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(constraints)
            .build()

        LocalAiConfig.updateModelStatus(
            context = context,
            state = LocalAiModelState.DOWNLOADING,
            downloadProgress = 0,
            lastError = null,
        )
        FinanceBridgePlugin.notifyTransactionsChanged()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelDownload(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        val existing = defaultModelFile(context)
        if (existing.exists() && existing.length() > 0L) {
            LocalAiConfig.updateModelStatus(
                context = context,
                state = LocalAiModelState.READY,
                modelFilePath = existing.absolutePath,
                modelFileSizeBytes = existing.length(),
                downloadProgress = 100,
                lastError = null,
            )
        } else {
            LocalAiConfig.updateModelStatus(
                context = context,
                state = LocalAiModelState.NOT_INSTALLED,
                downloadProgress = 0,
                lastError = null,
            )
        }
    }

    suspend fun importFromUri(context: Context, uri: Uri): LocalAiSettings = withContext(Dispatchers.IO) {
        val target = defaultModelFile(context)
        val temp = File(modelsDir(context), "${LocalAiSettings.DEFAULT_MODEL_FILE_NAME}.tmp")
        LocalAiConfig.updateModelStatus(
            context = context,
            state = LocalAiModelState.DOWNLOADING,
            downloadProgress = 0,
            lastError = null,
        )
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")
            input.use { ins ->
                FileOutputStream(temp).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (ins.read(buffer).also { read = it } != -1) {
                        out.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        totalBytes += read
                    }
                    out.fd.sync()
                }
            }
            if (totalBytes < 10_000_000L) {
                temp.delete()
                throw IllegalArgumentException("El archivo es demasiado pequeño para ser un modelo GGUF válido.")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            LocalAiConfig.updateModelStatus(
                context = context,
                state = LocalAiModelState.READY,
                modelFilePath = target.absolutePath,
                modelSha256 = sha,
                modelFileSizeBytes = totalBytes,
                downloadProgress = 100,
                lastError = null,
            )
        } catch (err: Exception) {
            temp.delete()
            Log.w(TAG, "model import failed type=${err.javaClass.simpleName}")
            LocalAiConfig.updateModelStatus(
                context = context,
                state = LocalAiModelState.ERROR,
                downloadProgress = 0,
                lastError = err.message ?: "Error al importar el modelo local.",
            )
        }
    }

    suspend fun deleteModel(context: Context): LocalAiSettings = withContext(Dispatchers.IO) {
        LlamaCppLlmEngine.unload()
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        val dir = modelsDir(context)
        dir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }
        LocalAiConfig.updateModelStatus(
            context = context,
            state = LocalAiModelState.NOT_INSTALLED,
            downloadProgress = 0,
            lastError = null,
        )
    }

    class ModelDownloadWorker(
        appContext: Context,
        params: WorkerParameters,
    ) : CoroutineWorker(appContext, params) {

        override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
            val target = defaultModelFile(applicationContext)
            val temp = File(modelsDir(applicationContext), "${LocalAiSettings.DEFAULT_MODEL_FILE_NAME}.part")
            var connection: HttpURLConnection? = null
            try {
                val existingBytes = if (temp.exists()) temp.length() else 0L
                connection = openWithRedirects(
                    initialUrl = LocalAiSettings.DEFAULT_MODEL_DOWNLOAD_URL,
                    rangeStartBytes = existingBytes,
                )
                val responseCode = connection.responseCode
                val isResuming = responseCode == HttpURLConnection.HTTP_PARTIAL
                if (responseCode != HttpURLConnection.HTTP_OK && !isResuming) {
                    throw IllegalStateException("HTTP $responseCode al descargar el modelo.")
                }

                val contentLength = connection.contentLengthLong.takeIf { it > 0L } ?: 0L
                val totalExpected = if (isResuming) existingBytes + contentLength else contentLength
                var downloaded = if (isResuming) existingBytes else 0L
                var lastReportedProgress = 0
                LocalAiConfig.updateModelStatus(
                    context = applicationContext,
                    state = LocalAiModelState.DOWNLOADING,
                    downloadProgress = 1,
                    modelFileSizeBytes = downloaded,
                )
                FinanceBridgePlugin.notifyTransactionsChanged()

                connection.inputStream.use { ins ->
                    FileOutputStream(temp, isResuming).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        while (ins.read(buffer).also { read = it } != -1) {
                            if (isStopped) {
                                return@withContext Result.retry()
                            }
                            out.write(buffer, 0, read)
                            downloaded += read
                            if (totalExpected > 0L) {
                                val pct = ((downloaded * 100L) / totalExpected).toInt().coerceIn(1, 99)
                                if (pct >= lastReportedProgress + 2) {
                                    lastReportedProgress = pct
                                    LocalAiConfig.updateModelStatus(
                                        context = applicationContext,
                                        state = LocalAiModelState.DOWNLOADING,
                                        downloadProgress = pct,
                                        modelFileSizeBytes = downloaded,
                                    )
                                    FinanceBridgePlugin.notifyTransactionsChanged()
                                }
                            }
                        }
                        out.fd.sync()
                    }
                }

                val sha = computeSha256(temp)
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                LocalAiConfig.updateModelStatus(
                    context = applicationContext,
                    state = LocalAiModelState.READY,
                    modelFilePath = target.absolutePath,
                    modelSha256 = sha,
                    modelFileSizeBytes = target.length(),
                    downloadProgress = 100,
                    lastError = null,
                )
                FinanceBridgePlugin.notifyTransactionsChanged()
                Result.success()
            } catch (err: Exception) {
                Log.w(TAG, "model download failed type=${err.javaClass.simpleName} msg=${err.message}")
                LocalAiConfig.updateModelStatus(
                    context = applicationContext,
                    state = LocalAiModelState.ERROR,
                    lastError = err.message ?: "No se pudo completar la descarga.",
                )
                FinanceBridgePlugin.notifyTransactionsChanged()
                Result.failure()
            } finally {
                connection?.disconnect()
            }
        }

        private fun openWithRedirects(initialUrl: String, rangeStartBytes: Long): HttpURLConnection {
            var currentUrl = initialUrl
            var hops = 0
            while (hops < 6) {
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "PersonalFinanceAndroid/1.1")
                    if (rangeStartBytes > 0L) {
                        setRequestProperty("Range", "bytes=$rangeStartBytes-")
                    }
                }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == HttpURLConnection.HTTP_SEE_OTHER ||
                    code == 307 || code == 308
                ) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IllegalStateException("Redirección vacía al descargar el modelo (HTTP $code).")
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    hops++
                    continue
                }
                return conn
            }
            throw IllegalStateException("Demasiadas redirecciones al descargar el modelo.")
        }

        private fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { ins ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (ins.read(buffer).also { read = it } != -1) {
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
