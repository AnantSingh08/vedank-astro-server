package com.vedank.session

import com.vedank.models.SessionStatus
import java.util.concurrent.ConcurrentHashMap

object SessionManager {

    private val sessions = ConcurrentHashMap<String, Session>()

    fun create(session: Session) {
        sessions[session.id] = session
    }

    fun get(sessionId: String): Session? = sessions[sessionId]

    fun remove(sessionId: String) {
        sessions.remove(sessionId)
    }

    fun getActiveSessionByUser(userId: String): Session? =
        sessions.values.find { it.userId == userId && it.status == SessionStatus.ACTIVE }

    fun getActiveSessionByAstrologer(astrologerId: String): Session? =
        sessions.values.find { it.astrologerId == astrologerId && it.status == SessionStatus.ACTIVE }
}