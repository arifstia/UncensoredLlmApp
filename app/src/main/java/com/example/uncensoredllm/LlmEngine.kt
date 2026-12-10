package com.example.uncensoredllm

import android.util.Log
import com.github.litl.llama.LlamaContext
import com.github.litl.llama.LlamaContextParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch

/**
 * Wrapper around llama.kt's LlamaContext for streaming generation.
 * Handles prompt formatting, sampling params, and token streaming.
 */
class LlmEngine(
    private val modelManager: ModelManager,
    private val coroutineScope: CoroutineScope
) {

    private var context: LlamaContext? = null
    private var currentModel: ModelInfo? = null
    private val TAG = "LlmEngine"

    // ----------------------------------------------------------------------
    // Public API
    // ----------------------------------------------------------------------

    /** Load a model (async, runs on IO). Returns true on success. */
    suspend fun loadModel(model: ModelInfo, customParams: LlamaContextParams? = null): Boolean {
        if (context != null && currentModel?.id == model.id) {
            Log.d(TAG, "Model ${model.name} already loaded")
            return true
        }
        close()
        val params = customParams ?: modelManager.defaultParams()
        context = modelManager.loadModel(model, params).await()
        currentModel = if (context != null) model else null
        return context != null
    }

    /** Generate completion with streaming tokens. Returns ReceiveChannel<String> for tokens. */
    fun generateStream(
        prompt: String,
        temperature: Float = 0.7f,
        topP: Float = 0.9f,
        topK: Int = 40,
        repeatPenalty: Float = 1.1f,
        maxTokens: Int = 2048,
        stopSequences: List<String> = emptyList()
    ): ReceiveChannel<String> = Channel<String>(capacity = 64).apply {
        coroutineScope.launch(Dispatchers.IO) {
            val ctx = context ?: run { close("Model not loaded"); return@launch }
            try {
                val completionParams = com.github.litl.llama.LlamaCompletionParams(
                    prompt = prompt,
                    maxTokens = maxTokens,
                    temperature = temperature,
                    topP = topP,
                    topK = topK,
                    repeatPenalty = repeatPenalty,
                    stopSequences = stopSequences,
                    // Mirostat (optional, disabled by default)
                    mirostat = 0,
                    mirostatTau = 5.0f,
                    mirostatEta = 0.1f,
                    // Grammar/JSON schema (optional)
                    grammar = null
                )

                ctx.completion(completionParams) { token ->
                    if (!isClosedForSend) {
                        trySend(token).isSuccess
                    } else {
                        false // stop generation
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Generation error", e)
                trySend("[ERROR: ${e.message}]")
            } finally {
                close()
            }
        }
    }

    /** Simple non-streaming completion (collects all tokens). */
    suspend fun generate(
        prompt: String,
        temperature: Float = 0.7f,
        topP: Float = 0.9f,
        topK: Int = 40,
        repeatPenalty: Float = 1.1f,
        maxTokens: Int = 2048,
        stopSequences: List<String> = emptyList()
    ): String = coroutineScope.async(Dispatchers.IO) {
        val channel = generateStream(prompt, temperature, topP, topK, repeatPenalty, maxTokens, stopSequences)
        val sb = StringBuilder()
        for (token in channel) {
            sb.append(token)
        }
        sb.toString()
    }.await()

    /** Check if model is loaded. */
    fun isModelLoaded(): Boolean = context != null

    /** Get currently loaded model info. */
    fun getCurrentModel(): ModelInfo? = currentModel

    /** Free native resources. */
    fun close(errorMsg: String? = null) {
        if (errorMsg != null) Log.w(TAG, errorMsg)
        context?.close()
        context = null
        currentModel = null
        Log.d(TAG, "Model context closed")
    }

    // ----------------------------------------------------------------------
    // Sampling Presets
    // ----------------------------------------------------------------------

    companion object {
        /** Creative writing, roleplay */
        val PRESET_CREATIVE = SamplingParams(
            temperature = 0.8f, topP = 0.95f, topK = 50, repeatPenalty = 1.1f
        )
        /** Balanced chat */
        val PRESET_BALANCED = SamplingParams(
            temperature = 0.7f, topP = 0.9f, topK = 40, repeatPenalty = 1.1f
        )
        /** Factual, coding, deterministic */
        val PRESET_PRECISE = SamplingParams(
            temperature = 0.3f, topP = 0.9f, topK = 20, repeatPenalty = 1.05f
        )
        /** Low temp for classification/extraction */
        val PRESET_DETERMINISTIC = SamplingParams(
            temperature = 0.1f, topP = 0.9f, topK = 10, repeatPenalty = 1.0f
        )
    }

    data class SamplingParams(
        val temperature: Float,
        val topP: Float,
        val topK: Int,
        val repeatPenalty: Float
    )
}