package com.example.uncensoredllm

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import com.github.litl.llama.LlamaContext
import com.github.litl.llama.LlamaContextParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

// ========================================================================
// Model Definitions
// ========================================================================

data class ModelInfo(
    val id: String,
    val name: String,
    val repoId: String,
    val filename: String,
    val sizeBytes: Long,
    val quant: String,
    val promptTemplate: PromptTemplateType,
    val description: String
) {
    val localPath: File
        get() = ModelManager.getModelDir().resolve(filename).toFile()

    val isDownloaded: Boolean
        get() = localPath.exists() && localPath.length() > sizeBytes * 9 / 10 // 90% size check

    val downloadUrl: String
        get() = "https://huggingface.co/$repoId/resolve/main/$filename"
}

enum class PromptTemplateType {
    LLAMA3_INSTRUCT,    // Dolphin, Llama 3, OpenChat, etc.
    ZEPHYR,             // Zephyr, some Mistral variants
    GEMMA_INSTRUCT,     // Gemma 2
    QWEN_CHAT,          // Qwen 2.5
    PHI3,               // Phi-3
    MISTRAL_INSTRUCT,   // Mistral 7B Instruct v0.1/v0.2
    CHATML,             // Generic ChatML (OpenAI style)
    CUSTOM
}

// ========================================================================
// Predefined Model List (Uncensored/Abliterated variants)
// ========================================================================

object ModelCatalog {
    val models = listOf(
        ModelInfo(
            id = "dolphin-2.9-llama3-8b-q4km",
            name = "Dolphin 2.9 Llama 3 8B (Q4_K_M)",
            repoId = "bartowski/Dolphin-2.9-Llama-3-8B-GGUF",
            filename = "Dolphin-2.9-Llama-3-8B-Q4_K_M.gguf",
            sizeBytes = 4_700_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.LLAMA3_INSTRUCT,
            description = "Uncensored, strong reasoning, Llama 3 base. Best all-rounder for 8GB+ RAM."
        ),
        ModelInfo(
            id = "zephyr-7b-beta-q4km",
            name = "Zephyr 7B Beta (Q4_K_M)",
            repoId = "TheBloke/zephyr-7B-beta-GGUF",
            filename = "zephyr-7b-beta.Q4_K_M.gguf",
            sizeBytes = 4_100_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.ZEPHYR,
            description = "DPO on synthetic data, helpful no-refusal style. Fast on 8GB."
        ),
        ModelInfo(
            id = "gemma-2-9b-abliterated-q4km",
            name = "Gemma 2 9B Abliterated (Q4_K_M)",
            repoId = "bartowski/gemma-2-9b-abliterated-GGUF",
            filename = "gemma-2-9b-abliterated-Q4_K_M.gguf",
            sizeBytes = 5_500_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.GEMMA_INSTRUCT,
            description = "Google base, Apache 2.0 license. Abliterated variant. Fits 8GB tight."
        ),
        ModelInfo(
            id = "qwen2.5-7b-instruct-abliterated-q4km",
            name = "Qwen 2.5 7B Instruct Abliterated (Q4_K_M)",
            repoId = "bartowski/Qwen2.5-7B-Instruct-Abliterated-GGUF",
            filename = "Qwen2.5-7B-Instruct-Abliterated-Q4_K_M.gguf",
            sizeBytes = 4_300_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.QWEN_CHAT,
            description = "Strong multilingual & coding. Apache 2.0. Good 8GB fit."
        ),
        ModelInfo(
            id = "phi-3.5-mini-instruct-q4km",
            name = "Phi-3.5 Mini Instruct (Q4_K_M)",
            repoId = "microsoft/Phi-3.5-mini-instruct-GGUF",
            filename = "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            sizeBytes = 2_300_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.PHI3,
            description = "Microsoft, MIT license. Small, fast, strong reasoning. Leaves RAM headroom."
        ),
        ModelInfo(
            id = "openchat-3.5-7b-q4km",
            name = "OpenChat 3.5 7B (Q4_K_M)",
            repoId = "TheBloke/openchat_3.5-GGUF",
            filename = "openchat_3.5.Q4_K_M.gguf",
            sizeBytes = 4_100_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.LLAMA3_INSTRUCT,
            description = "High MT-Bench, few-shot capable. Fits 8GB well."
        ),
        ModelInfo(
            id = "mistral-7b-instruct-v0.3-q4km",
            name = "Mistral 7B Instruct v0.3 (Q4_K_M)",
            repoId = "TheBloke/Mistral-7B-Instruct-v0.3-GGUF",
            filename = "mistral-7b-instruct-v0.3.Q4_K_M.gguf",
            sizeBytes = 4_100_000_000L,
            quant = "Q4_K_M",
            promptTemplate = PromptTemplateType.MISTRAL_INSTRUCT,
            description = "Apache 2.0. Solid base. Not uncensored by default but works with custom system prompt."
        )
    )

    fun getById(id: String): ModelInfo? = models.find { it.id == id }
    val defaultModel: ModelInfo = models.first()
}

// ========================================================================
// Model Manager
// ========================================================================

class ModelManager(private val application: Application) {

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    companion object {
        fun getModelDir(): File {
            // Use app-specific files directory (scoped storage, no permission needed)
            // Returns: /data/user/0/com.example.uncensoredllm/files/models/
            return File(applicationContext?.filesDir?.parentFile ?: "/data/local/tmp", "models")
        }

        private var applicationContext: Context? = null
        fun init(context: Context) { applicationContext = context.applicationContext }
    }

    init {
        ModelManager.init(application)
        getModelDir().mkdirs()
    }

    // ----------------------------------------------------------------------
    // Download via WorkManager (background, survives app kill, shows notification)
    // ----------------------------------------------------------------------
    fun downloadModel(model: ModelInfo, onProgress: (Float) -> Unit, onComplete: (Boolean, String?) -> Unit) {
        val workRequest = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(androidx.work.Data.Builder()
                .putString("model_id", model.id)
                .putString("download_url", model.downloadUrl)
                .putString("filename", model.filename)
                .putLong("expected_size", model.sizeBytes)
                .build())
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build())
            .build()

        WorkManager.getInstance(application).enqueueUniqueWork(
            "download_${model.id}",
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        // Observe progress via WorkManager's LiveData (simplified: poll or use callback)
        // For simplicity, we use a callback bridge via WorkManager's progress API
        // In a real app, you'd observe WorkInfo via LiveData/Flow
        observeDownloadProgress(model.id, onProgress, onComplete)
    }

    private fun observeDownloadProgress(workName: String, onProgress: (Float) -> Unit, onComplete: (Boolean, String?) -> Unit) {
        // Simplified: poll every 2s. Production: use WorkManager.getWorkInfoByIdLiveData
        application.coroutineScope.launch {
            var lastProgress = 0f
            while (true) {
                val workInfo = WorkManager.getInstance(application).getWorkInfosForUniqueWork(workName).await().firstOrNull()
                if (workInfo != null) {
                    val progress = workInfo.progress.getFloat("progress", 0f)
                    if (progress != lastProgress) {
                        onProgress(progress)
                        lastProgress = progress
                    }
                    if (workInfo.state.isFinished) {
                        val success = workInfo.state == androidx.work.WorkInfo.State.SUCCEEDED
                        val error = workInfo.outputData.getString("error")
                        onComplete(success, error)
                        return@launch
                    }
                }
                kotlinx.coroutines.delay(2000)
            }
        }
    }

    // ----------------------------------------------------------------------
    // Load model into LlamaContext
    // ----------------------------------------------------------------------
    suspend fun loadModel(model: ModelInfo, params: LlamaContextParams = defaultParams()): LlamaContext? {
        val file = model.localPath
        if (!file.exists()) return null
        return withContext(Dispatchers.IO) {
            try {
                LlamaContext.fromFile(file.absolutePath, params)
            } catch (e: Exception) {
                Log.e("ModelManager", "Failed to load model ${model.name}", e)
                null
            }
        }
    }

    fun defaultParams(): LlamaContextParams = LlamaContextParams().apply {
        nGpuLayers = -1          // All layers to GPU (Vulkan on Adreno 740)
        flashAttn = true         // Flash attention (faster, less VRAM)
        ctxSize = 8192           // Context window (adjust based on RAM)
        batchSize = 512
        ubatchSize = 512
        ropeFreqBase = 10000.0
        ropeFreqScale = 1.0
        // Embeddings disabled by default (saves memory)
    }

    // ----------------------------------------------------------------------
    // Utilities
    // ----------------------------------------------------------------------
    fun deleteModel(model: ModelInfo): Boolean {
        return model.localPath.delete()
    }

    fun getFreeSpaceBytes(): Long {
        val stat = android.os.StatFs(getModelDir().absolutePath)
        return stat.availableBlocksLong * stat.blockSizeLong
    }
}

// ========================================================================
// WorkManager Worker for Download
// ========================================================================

class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result {
        val modelId = inputData.getString("model_id") ?: return Result.failure()
        val url = inputData.getString("download_url") ?: return Result.failure()
        val filename = inputData.getString("filename") ?: return Result.failure()
        val expectedSize = inputData.getLong("expected_size", -1)

        val destFile = ModelManager.getModelDir().resolve(filename).toFile()
        val tempFile = File(destFile.parentFile, "${filename}.part")

        return try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("No response body")
                val contentLength = body.contentLength()
                val sink = tempFile.sink().buffer()
                var downloaded = 0L
                var lastReport = 0L
                val source = body.source()

                while (true) {
                    val read = source.read(sink.buffer, 8192)
                    if (read == -1L) break
                    downloaded += read
                    // Report progress every ~10MB
                    if (downloaded - lastReport > 10_000_000) {
                        val progress = if (contentLength > 0) (downloaded.toFloat() / contentLength) * 100f else 0f
                        setProgress(androidx.work.Data.Builder().putFloat("progress", progress).build())
                        lastReport = downloaded
                    }
                }
                sink.flush()
                sink.close()
            }

            // Verify size
            if (expectedSize > 0 && destFile.length() < expectedSize * 9 / 10) {
                throw IOException("Download size mismatch: expected ~$expectedSize, got ${destFile.length()}")
            }

            // Atomic rename
            if (!tempFile.renameTo(destFile)) {
                throw IOException("Failed to rename temp file")
            }

            setProgress(androidx.work.Data.Builder().putFloat("progress", 100f).build())
            Result.success()
        } catch (e: Exception) {
            tempFile.delete()
            Result.failure(androidx.work.Data.Builder().putString("error", e.message ?: "Unknown error").build())
        }
    }
}