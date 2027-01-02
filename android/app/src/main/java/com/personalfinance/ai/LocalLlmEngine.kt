package com.personalfinance.ai

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.nehuatl.llamacpp.LlamaAndroid

/**
 * Abstraction over the on-device GGUF inference runtime so unit tests can verify
 * prompt formatting, JSON parsing, and guardrails on the JVM without native libs.
 */
interface LocalLlmEngine {
    fun isLoaded(): Boolean
    suspend fun load(modelPath: String): Boolean
    suspend fun extractJson(systemPrompt: String, userPrompt: String, jsonSchema: String): String?
    suspend fun unload()
}

/**
 * Android implementation backed by `io.github.ljcamargo:llamacpp-kotlin` (llama.cpp JNI)
 * running Qwen3-1.7B Q4_K_M strictly offline with:
 * - mmap enabled (keeps heap/RAM footprint low on 8 GB Galaxy A15),
 * - 4 CPU threads (balanced for Helio G99 performance cores),
 * - short context window (`n_ctx = 1024`),
 * - thinking mode disabled via `/no_think` directive,
 * - mutex guard so only one inference runs at a time.
 */
object LlamaCppLlmEngine : LocalLlmEngine {
    private val mutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var engine: LlamaAndroid? = null

    @Volatile
    private var contextId: Int? = null

    @Volatile
    private var loadedModelPath: String? = null

    fun attachContext(context: Context) {
        appContext = context.applicationContext
    }

    override fun isLoaded(): Boolean = contextId != null && loadedModelPath != null

    override suspend fun load(modelPath: String): Boolean = mutex.withLock {
        if (contextId != null && loadedModelPath == modelPath) return true
        releaseLocked()
        val ctx = appContext ?: return false
        return runCatching {
            val llama = LlamaAndroid(ctx.contentResolver)
            val result = llama.startEngine(
                mapOf(
                    "model" to modelPath,
                    "use_mlock" to false,
                    "use_mmap" to true,
                    "n_ctx" to 1024,
                    "n_batch" to 256,
                    "n_threads" to 4,
                    "n_gpu_layers" to 0,
                    "embedding" to false,
                ),
                { /* ignore load progress logs to keep memory/logcat clean */ },
            )
            val id = (result?.get("contextId") as? Number)?.toInt()
                ?: (result?.get("id") as? Number)?.toInt()
                ?: return@runCatching false
            engine = llama
            contextId = id
            loadedModelPath = modelPath
            true
        }.getOrDefault(false)
    }

    override suspend fun extractJson(
        systemPrompt: String,
        userPrompt: String,
        jsonSchema: String,
    ): String? = mutex.withLock {
        val llama = engine ?: return null
        val id = contextId ?: return null
        val prompt = buildString {
            append("<|im_start|>system\n")
            append(systemPrompt.trim())
            append("\nResponde ÚNICAMENTE con un objeto JSON válido que cumpla este esquema:\n")
            append(jsonSchema.trim())
            append("<|im_end|>\n")
            append("<|im_start|>user\n")
            append("/no_think\n")
            append(userPrompt.trim())
            append("<|im_end|>\n")
            append("<|im_start|>assistant\n")
        }
        return runCatching {
            val response = llama.launchCompletion(
                id,
                mapOf(
                    "prompt" to prompt,
                    "n_predict" to 220,
                    "temperature" to 0.0,
                    "top_p" to 0.9,
                    "top_k" to 20,
                    "penalty_repeat" to 1.05,
                    "stop" to listOf("<|im_end|>", "<|endoftext|>"),
                ),
            )
            (response?.get("text") as? String)
                ?: (response?.get("content") as? String)
        }.getOrNull()
    }

    override suspend fun unload() = mutex.withLock {
        releaseLocked()
    }

    private fun releaseLocked() {
        val llama = engine
        val id = contextId
        if (llama != null && id != null) {
            runCatching { llama.releaseContext(id) }
        }
        engine = null
        contextId = null
        loadedModelPath = null
    }
}
