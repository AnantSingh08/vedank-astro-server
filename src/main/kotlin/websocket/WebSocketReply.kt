package com.vedank.websocket

import com.vedank.models.SessionStatus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * All outbound server → client frames.
 *
 * Serialized as polymorphic JSON with discriminator field "type".
 * Each subclass declares its wire value via @SerialName — do NOT add a
 * `type` property; that clashes with the discriminator in kotlinx.serialization 2.x.
 */
@Serializable
sealed class WebSocketReply {

    @Serializable
    @SerialName("SESSION_CREATED")
    data class SessionCreated(
        val sessionId: String,
    ) : WebSocketReply()

    @Serializable
    @SerialName("SESSION_INCOMING")
    data class SessionIncoming(
        val sessionId: String,
        val userId: String,
    ) : WebSocketReply()

    /** Sent to both parties when a session transitions to ACTIVE. */
    @Serializable
    @SerialName("SESSION_STARTED")
    data class SessionStarted(
        val sessionId: String,
    ) : WebSocketReply()

    /** Sent to both user and astrologer after SESSION_RESPONSE is processed. */
    @Serializable
    @SerialName("SESSION_UPDATED")
    data class SessionUpdated(
        val sessionId: String,
        val status: SessionStatus,
    ) : WebSocketReply()

    /** Minimal shape for now; extend with e.g. totalCost when billing completes. */
    @Serializable
    @SerialName("SESSION_ENDED")
    data class SessionEnded(
        val sessionId: String,
    ) : WebSocketReply()

    @Serializable
    @SerialName("LOW_BALANCE")
    data class LowBalance(
        val sessionId: String,
    ) : WebSocketReply()

    @Serializable
    @SerialName("ACK")
    data class Ack(
        val handled: String,
        val sessionId: String? = null,
    ) : WebSocketReply()

    @Serializable
    @SerialName("ERROR")
    data class Error(
        val message: String,
    ) : WebSocketReply()
}
