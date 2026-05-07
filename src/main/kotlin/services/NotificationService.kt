package com.vedank.services

import com.vedank.websocket.ConnectionManager
import com.vedank.websocket.WebSocketReply
import io.ktor.websocket.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Delivers server-push events to connected clients via [ConnectionManager].
 * All notification logic lives here — callers pass plain domain values.
 * Uses the shared [Json] instance from composition root (same as WebSocket route) to avoid config drift.
 */
open class NotificationService(
    private val json: Json,
) {

    /** Notify the astrologer of an incoming session request. */
    suspend fun notifyAstrologer(astrologerId: String, sessionId: String, userId: String) {
        val event = WebSocketReply.SessionIncoming(sessionId = sessionId, userId = userId)
        notifyConnection(astrologerId, event)
    }

    /** Push the same frame to both parties (e.g. SESSION_STARTED, SESSION_UPDATED). */
    suspend fun notifyBoth(userId: String, astrologerId: String, reply: WebSocketReply) {
        notifyConnection(userId, reply)
        notifyConnection(astrologerId, reply)
    }

    /**
     * Send any [WebSocketReply] to a connected client by id.
     * Logs and returns silently if the client is not connected.
     */
    open suspend fun notifyConnection(connectionId: String, reply: WebSocketReply) {
        val connection = ConnectionManager.getConnection(connectionId)

        if (connection == null) {
            println("$connectionId is not connected — ${reply::class.simpleName} not delivered")
            return
        }

        connection.send(Frame.Text(json.encodeToString<WebSocketReply>(reply)))
    }
}
