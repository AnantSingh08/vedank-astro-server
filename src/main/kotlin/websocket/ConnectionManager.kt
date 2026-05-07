package com.vedank.websocket

import io.ktor.websocket.WebSocketSession
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks all active WebSocket sessions keyed by client id (userId or astrologerId).
 * Thread-safe. No business logic.
 */
object ConnectionManager {

    private val connections = ConcurrentHashMap<String, WebSocketSession>()

    fun addConnection(userId: String, session: WebSocketSession) {
        connections[userId] = session
    }

    fun getConnection(userId: String): WebSocketSession? = connections[userId]

    fun removeConnection(userId: String) {
        connections.remove(userId)
    }
}
