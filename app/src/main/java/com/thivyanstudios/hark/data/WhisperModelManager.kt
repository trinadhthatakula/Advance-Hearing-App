package com.thivyanstudios.hark.data

import android.content.Context
import com.thivyanstudios.hark.data.model.WhisperModel
import com.thivyanstudios.hark.di.IoDispatcher
import com.thivyanstudios.hark.util.HarkLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WhisperModelManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private val okHttpClient = OkHttpClient()
    
    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

    private val _modelStoreUpdateTrigger = MutableStateFlow(System.currentTimeMillis())
    val modelStoreUpdateTrigger: StateFlow<Long> = _modelStoreUpdateTrigger.asStateFlow()

    fun notifyModelStoreChanged() {
        _modelStoreUpdateTrigger.update { it + 1 }
    }

    val availableModels = listOf(
        WhisperModel(
            id = "ggml-base-q8_0",
            name = "Base (Standard)",
            description = "Good balance of speed and accuracy. Best for most devices.",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q8_0.bin",
            sizeBytes = 81_768_585L,
            sha256 = "c577b9a86e7e048a0b7eada054f4dd79a56bbfa911fbdacf900ac5b567cbb7d9"
        ),
        WhisperModel(
            id = "ggml-tiny.en-q8_0",
            name = "Tiny (Fastest)",
            description = "Lowest battery usage, but less accurate.",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.en-q8_0.bin",
            sizeBytes = 43_550_795L,
            sha256 = "5bc2b3860aa151a4c6e7bb095e1fcce7cf12c7b020ca08dcec0c6d018bb7dd94"
        ),
        WhisperModel(
            id = "ggml-base.en-q8_0",
            name = "Base English (Improved)",
            description = "Optimized for English speech.",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q8_0.bin",
            sizeBytes = 81_781_811L,
            sha256 = "a4d4a0768075e13cfd7e19df3ae2dbc4a68d37d36a7dad45e8410c9a34f8c87e"
        ),
        WhisperModel(
            id = "ggml-large-v3-turbo-q5_0",
            name = "Turbo (Flagship Only)",
            description = "Maximum accuracy. Requires a modern, powerful device.",
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin",
            sizeBytes = 574_041_195L,
            sha256 = "394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2"
        )
    )

    private val locks = availableModels.associate { it.id to Mutex() }
    private val verifiedTimes = ConcurrentHashMap<String, Long>()
    val downloadedIds = modelStoreUpdateTrigger.map {
        availableModels.filter(::isModelDownloaded).map { it.id }.toSet()
    }.flowOn(ioDispatcher)

    // Called on IO. Existing installations are verified once per unchanged file per process.
    fun isModelDownloaded(model: WhisperModel): Boolean {
        if (model.isAsset) return true
        val file = File(context.filesDir, model.fileName)
        if (file.length() != model.sizeBytes) return false
        val modified = file.lastModified()
        if (verifiedTimes[model.id] == modified) return true
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { input ->
                val buffer = ByteArray(65536)
                var count = input.read(buffer)
                while (count != -1) {
                    digest.update(buffer, 0, count)
                    count = input.read(buffer)
                }
            }
            (digest.digest().toHexString() == model.sha256).also { if (it) verifiedTimes[model.id] = modified }
        } catch (_: IOException) {
            false
        }
    }

    suspend fun downloadModel(model: WhisperModel): Boolean = withContext(ioDispatcher) {
        locks.getValue(model.id).withLock {
            if (isModelDownloaded(model)) return@withLock true
            val file = File(context.filesDir, model.fileName)
            val partial = File(context.filesDir, "${model.fileName}.part")
            val digest = MessageDigest.getInstance("SHA-256")
            _downloadProgress.update { it + (model.id to 0f) }
            try {
                val request = Request.Builder().url(model.url).build()
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    response.body.byteStream().use { input ->
                        partial.outputStream().buffered().use { output ->
                            val buffer = ByteArray(65536)
                            var written = 0L
                            var count = input.read(buffer)
                            while (count != -1) {
                                ensureActive()
                                written += count
                                if (written > model.sizeBytes) throw IOException("Unexpected model size")
                                digest.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                                _downloadProgress.update { it + (model.id to written.toFloat() / model.sizeBytes) }
                                count = input.read(buffer)
                            }
                        }
                    }
                }
                if (partial.length() != model.sizeBytes || digest.digest().toHexString() != model.sha256) {
                    throw IOException("Model verification failed")
                }
                ensureActive()
                Files.move(partial.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                verifiedTimes[model.id] = file.lastModified()
                notifyModelStoreChanged()
                true
            } catch (e: IOException) {
                HarkLog.e("WhisperModelManager", "Download failed for ${model.name}", e)
                false
            } finally {
                partial.delete()
                _downloadProgress.update { it - model.id }
            }
        }
    }

    suspend fun deleteModel(modelId: String): Boolean = withContext(ioDispatcher) {
        val model = availableModels.find { it.id == modelId } ?: return@withContext false
        locks.getValue(model.id).withLock {
            val deleted = File(context.filesDir, model.fileName).delete()
            if (deleted) {
                verifiedTimes.remove(modelId)
                notifyModelStoreChanged()
            }
            deleted
        }
    }
}
