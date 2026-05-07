package com.vedank.models.dto

import com.vedank.models.SessionMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.serialization.json.Json

class WebSocketRequestJsonTest {

    private val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    @Test
    fun `decodes SESSION_REQUEST payload`() {
        val text = """{"type":"SESSION_REQUEST","astrologerId":"astro_123"}"""
        val event = json.decodeFromString<WebSocketRequest>(text)
        assertIs<SessionRequest>(event)
        assertEquals("astro_123", event.astrologerId)
        assertEquals(SessionMode.CHAT, event.mode)
    }

    @Test
    fun `decodes SESSION_RESPONSE payload`() {
        val text = """{"type":"SESSION_RESPONSE","sessionId":"sess-xyz","action":"ACCEPT"}"""
        val event = json.decodeFromString<WebSocketRequest>(text)
        assertIs<SessionResponse>(event)
        assertEquals("sess-xyz", event.sessionId)
        assertEquals("ACCEPT", event.action)
    }
}
