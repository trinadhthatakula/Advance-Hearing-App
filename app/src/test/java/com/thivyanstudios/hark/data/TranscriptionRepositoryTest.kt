package com.thivyanstudios.hark.data

import com.thivyanstudios.hark.data.local.TranscriptionDao
import com.thivyanstudios.hark.data.local.TranscriptionEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TranscriptionRepositoryTest {
    private val dao = mock<TranscriptionDao> {
        on { getAllTranscriptions() } doReturn flowOf(emptyList())
    }

    @Test
    fun discardDropsTextAndRepeatedSavePersistsOnlyOneSnapshot() = runTest {
        val history = TranscriptionRepository(dao, StandardTestDispatcher(testScheduler))
        history.append("discard me")
        history.discard()
        history.save { error("unexpected failure") }
        history.append("first")
        history.append("conversation")
        history.save { error("unexpected failure") }
        history.save { error("unexpected failure") }
        history.append("next")
        testScheduler.runCurrent()

        val entry = argumentCaptor<TranscriptionEntity>()
        verify(dao).insertTranscription(entry.capture())
        assertEquals("first conversation", entry.firstValue.text)
        assertEquals("next", history.transcription.value)
    }

    @Test
    fun failedSaveRestoresTheSnapshotAlongsideNewCaptions() = runTest {
        whenever(dao.insertTranscription(any())).thenThrow(IllegalStateException("write failed"))
        val history = TranscriptionRepository(dao, StandardTestDispatcher(testScheduler))
        var failureReported = false
        history.append("original")
        history.save { failureReported = true }
        history.append("next")
        testScheduler.runCurrent()
        assertTrue(failureReported)
        assertEquals("original next", history.transcription.value)
    }
}
