package com.thivyanstudios.hark.data

import com.thivyanstudios.hark.data.local.TranscriptionDao
import com.thivyanstudios.hark.data.local.TranscriptionEntity
import com.thivyanstudios.hark.di.IoDispatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Singleton
class TranscriptionRepository @Inject constructor(
    private val transcriptionDao: TranscriptionDao,
    @IoDispatcher ioDispatcher: CoroutineDispatcher
) {
    private val writes = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val draft = MutableStateFlow("")
    val transcription = draft.asStateFlow()

    fun append(text: String) {
        draft.update { previous -> if (previous.isBlank()) text else "$previous $text" }
    }

    fun discard() { draft.value = "" }

    // The final write belongs to the app and can finish after service teardown.
    fun save(onFailure: () -> Unit) {
        val snapshot = draft.getAndUpdate { "" }
        if (snapshot.isBlank()) return
        writes.launch {
            try {
                transcriptionDao.insertTranscription(TranscriptionEntity(text = snapshot))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                draft.update { if (it.isBlank()) snapshot else "$snapshot $it" }
                onFailure()
            }
        }
    }

    val allTranscriptions: Flow<List<TranscriptionEntity>> = transcriptionDao.getAllTranscriptions()

    suspend fun deleteAll() {
        transcriptionDao.deleteAll()
    }

    suspend fun delete(id: Long) {
        transcriptionDao.deleteById(id)
    }
}
