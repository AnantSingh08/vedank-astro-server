package com.vedank.models.dto

import com.vedank.models.SessionMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class WebSocketRequest {
    abstract val type: String
}

@Serializable
@SerialName("SESSION_REQUEST")
data class SessionRequest(
    override val type: String = "SESSION_REQUEST",
    val astrologerId: String,
    val mode: SessionMode = SessionMode.CHAT,
) : WebSocketRequest()

@Serializable
@SerialName("SESSION_RESPONSE")
data class SessionResponse(
    override val type: String = "SESSION_RESPONSE",
    val sessionId: String,
    val action: String,
) : WebSocketRequest()

