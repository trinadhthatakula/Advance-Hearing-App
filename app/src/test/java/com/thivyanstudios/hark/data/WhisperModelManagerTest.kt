package com.thivyanstudios.hark.data

import android.content.Context
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class WhisperModelManagerTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun interruptedOrInvalidDownloadsAreUnavailableUntilVerifiedRetry() = runTest {
        val context = mock<Context> { on { filesDir } doReturn files.root }
        val manager = WhisperModelManager(context, Dispatchers.IO)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val expected = "expected contents".toByteArray()
        val model = manager.availableModels.first().copy(
            url = "http://127.0.0.1:${server.address.port}/model",
            sizeBytes = expected.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(expected).toHexString()
        )
        val saved = File(files.root, model.fileName)
        val partial = File(files.root, "${model.fileName}.part")
        partial.writeBytes(expected)
        assertFalse(manager.isModelDownloaded(model))
        saved.writeBytes(ByteArray(expected.size))
        assertFalse(manager.isModelDownloaded(model))
        saved.delete()
        val responses = ArrayDeque(listOf(
            503 to "unavailable".toByteArray(),
            200 to expected.copyOf(4),
            200 to ByteArray(expected.size),
            200 to expected
        ))
        server.createContext("/model") { exchange ->
            val (code, body) = responses.removeFirst()
            exchange.sendResponseHeaders(code, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            repeat(3) {
                assertFalse(manager.downloadModel(model))
                assertFalse(saved.exists())
                assertFalse(partial.exists())
            }
            assertTrue(manager.downloadModel(model))
            assertTrue(manager.isModelDownloaded(model))
            assertArrayEquals(expected, saved.readBytes())
            assertFalse(partial.exists())
        } finally {
            server.stop(0)
        }
    }
}
