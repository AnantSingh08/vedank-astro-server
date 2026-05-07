package com.vedank.websocket

import com.vedank.models.SessionStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class WebSocketReplySerializationTest {

    /** Match Application.configureRouting — single canonical shape. */
    private val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    @Test
    fun `encodes SessionCreated with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.SessionCreated(sessionId = "sess-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"SESSION_CREATED","sessionId":"sess-1"}""", result)
    }

    @Test
    fun `encodes SessionIncoming with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.SessionIncoming(sessionId = "sess-1", userId = "user-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"SESSION_INCOMING","sessionId":"sess-1","userId":"user-1"}""", result)
    }

    @Test
    fun `encodes SessionStarted with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.SessionStarted(sessionId = "sess-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"SESSION_STARTED","sessionId":"sess-1"}""", result)
    }

    @Test
    fun `encodes SessionUpdated with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.SessionUpdated(
            sessionId = "sess-1",
            status = SessionStatus.CANCELLED,
        )
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"SESSION_UPDATED","sessionId":"sess-1","status":"CANCELLED"}""", result)
    }

    @Test
    fun `encodes SessionEnded with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.SessionEnded(sessionId = "sess-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"SESSION_ENDED","sessionId":"sess-1"}""", result)
    }

    @Test
    fun `encodes LowBalance with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.LowBalance(sessionId = "sess-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"LOW_BALANCE","sessionId":"sess-1"}""", result)
    }

    @Test
    fun `encodes Ack with correct type discriminator`() {
        val reply: WebSocketReply = WebSocketReply.Ack(handled = "SESSION_STARTED", sessionId = "sess-1")
        val result = json.encodeToString<WebSocketReply>(reply)
        assertEquals("""{"type":"ACK","handled":"SESSION_STARTED","sessionId":"sess-1"}""", result)
    }
}
