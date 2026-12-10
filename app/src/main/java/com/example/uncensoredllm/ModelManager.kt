package com.example.uncensoredllm

import android.content.Context
import android.os.StatFs
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ModelInfo(
    val id: String,
    val name: String,
    val repoId: String,
    val filename: String,
    val sizeBytes: Long,
    val quant: String,
    val description: String
) {
    val downloadUrl: String
        get() = "https://huggingface.co/$repoId/resolve/main/$filename"
}

object ModelCatalog {
    val models = listOf(
        ModelInfo(
            id = "dolphin-2.9-llama3-8b-q4km",
            name = "Dolphin 2.9 Llama 3 8B (Q4_K_M)",
            repoId = "bartowski/Dolphin-2.9-Llama-3-8B-GGUF",
            filename = "Dolphin-2.9-Llama-3-8B-Q4_K_M.gguf",
            sizeBytes = 4_920_000_000L,
            quant = "Q4_K_M",
            description = "Uncensored, strong reasoning, Llama 3 base. Best all-rounder for 8GB+ RAM."
        ),
        ModelInfo(
            id = "zephyr-7b-beta-q4km",
            name = "Zephyr 7B Beta (Q4_K_M)",
            repoId = "TheBloke/zephyr-7B-beta-GGUF",
            filename = "zephyr-7b-beta.Q4_K_M.gguf",
            sizeBytes = 4_370_000_000L,
            quant = "Q4_K_M",
            description = "DPO on synthetic data, helpful no-refusal style. Fast on 8GB."
        ),
        ModelInfo(
            id = "gemma-2-9b-abliterated-q4km",
            name = "Gemma 2 9B Abliterated (Q4_K_M)",
            repoId = "bartowski/gemma-2-9b-abliterated-GGUF",
            filename = "gemma-2-9b-abliterated-Q4_K_M.gguf",
            sizeBytes = 5_760_000_000L,
            quant = "Q4_K_M",
            description = "Google base, Apache 2.0 license. Abliterated variant. 12GB RAM recommended."
        ),
        ModelInfo(
            id = "qwen2.5-7b-instruct-abliterated-q4km",
            name = "Qwen 2.5 7B Instruct Abliterated (Q4_K_M)",
            repoId = "bartowski/Qwen2.5-7B-Instruct-Abliterated-GGUF",
            filename = "Qwen2.5-7B-Instruct-Abliterated-Q4_K_M.gguf",
            sizeBytes = 4_680_000_000L,
            quant = "Q4_K_M",
            description = "Strong multilingual & coding. Apache 2.0. Good 8GB fit."
        ),
        ModelInfo(
            id = "phi-3.5-mini-instruct-q4km",
            name = "Phi-3.5 Mini Instruct (Q4_K_M)",
            repoId = "bartowski/Phi-3.5-mini-instruct-GGUF",
            filename = "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            sizeBytes = 2_390_000_000L,
            quant = "Q4_K_M",
            description = "Microsoft, MIT license. Small, fast, strong reasoning. Leaves RAM headroom."
        ),
        ModelInfo(
            id = "openchat-3.5-7b-q4km",
            name = "OpenChat 3.5 7B (Q4_K_M)",
            repoId = "TheBloke/openchat-3.5-0106-GGUF",
            filename = "openchat-3.5-0106.Q4_K_M.gguf",
            sizeBytes = 4_370_000_000L,
            quant = "Q4_K_M",
            description = "High MT-Bench, few-shot capable. Fits 8GB well."
        ),
        ModelInfo(
            id = "mistral-7b-instruct-v0.3-q4km",
            name = "Mistral 7B Instruct v0.3 (Q4_K_M)",
            repoId = "bartowski/Mistral-7B-Instruct-v0.3-GGUF",
            filename = "Mistral-7B-Instruct-v0.3-Q4_K_M.gguf",
            sizeBytes = 4_370_000_000L,
            quant = "Q4_K_M",
            description = "Apache 2.0. Solid base. Pair with custom system prompt."
        )
    )

    fun getById(id: String): ModelInfo? = models.find { it.id == id }
    val defaultModel: ModelInfo = models.first()
}

class ModelManager(private val context: Context) {

    fun modelDir(): File {
        val dir = File(context.filesDir, "models")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun localFile(model: ModelInfo): File = File(modelDir(), model.filename)

    fun isDownloaded(model: ModelInfo): Boolean {
        val f = localFile(model)
        return f.exists() && f.length() > model.sizeBytes * 9 / 10
    }

    fun deleteModel(model: ModelInfo): Boolean = localFile(model).delete()

    fun freeSpaceBytes(): Long {
        val stat = StatFs(modelDir().absolutePath)
        return stat.availableBlocksLong * stat.blockSizeLong
    }

    fun enqueueDownload(model: ModelInfo) {
        val workRequest = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(
                workDataOf(
                    "model_id" to model.id,
                    "download_url" to model.downloadUrl,
                    "filename" to model.filename,
                    "expected_size" to model.sizeBytes
                )
            )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag("download_${model.id}")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "download_${model.id}",
            ExistingWorkPolicy.KEEP,
            workRequest
        )
    }

    fun cancelDownload(model: ModelInfo) {
        WorkManager.getInstance(context).cancelUniqueWork("download_${model.id}")
    }

    fun downloadWorkName(model: ModelInfo): String = "download_${model.id}"
}

class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString("download_url") ?: return@withContext Result.failure()
        val filename = inputData.getString("filename") ?: return@withContext Result.failure()
        val expectedSize = inputData.getLong("expected_size", -1L)

        val dir = File(applicationContext.filesDir, "models").apply { mkdirs() }
        val destFile = File(dir, filename)
        val tempFile = File(dir, "$filename.part")

        try {
            val existing = if (tempFile.exists()) tempFile.length() else 0L
            val requestBuilder = Request.Builder().url(url)
            if (existing > 0) {
                requestBuilder.header("Range", "bytes=$existing-")
            }
            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    throw IOException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Empty body")
                val contentLength = body.contentLength()
                val total = if (contentLength > 0) existing + contentLength else expectedSize
                val append = response.code == 206 && existing > 0
                val fos = java.io.FileOutputStream(tempFile, append)
                val sink = fos.sink().buffer()
                sink.use { out ->
                    val source = body.source()
                    var downloaded = if (append) existing else 0L
                    var lastReport = downloaded
                    val buffer = ByteArray(8 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReport > 5_000_000L) {
                            val progress = if (total > 0) (downloaded.toFloat() / total.toFloat()) * 100f else 0f
                            setProgress(workDataOf("progress" to progress, "downloaded" to downloaded))
                            lastReport = downloaded
                        }
                    }
                    out.flush()
                }
            }

            if (expectedSize > 0 && tempFile.length() < expectedSize * 9 / 10) {
                throw IOException("Download incomplete: ${tempFile.length()} / $expectedSize")
            }
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) throw IOException("Failed to finalize download")
            Result.success(workDataOf("progress" to 100f))
        } catch (e: Exception) {
            Log.e("ModelDownloadWorker", "Download failed", e)
            // keep .part for resume
            Result.failure(workDataOf("error" to (e.message ?: "Unknown error")))
        }
    }
}
