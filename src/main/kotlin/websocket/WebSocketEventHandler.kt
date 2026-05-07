package com.vedank.websocket

import com.vedank.models.SessionStatus
import com.vedank.models.dto.SessionRequest
import com.vedank.models.dto.SessionResponse
import com.vedank.models.dto.WebSocketRequest
import com.vedank.services.NotificationService
import com.vedank.services.SessionService

/**
 * WebSocket adapter — orchestrates service calls, owns no business logic.
 * Session rules live in [SessionService]; delivery rules live in [NotificationService].
 */
class WebSocketEventHandler(
    private val sessionService: SessionService,
    private val notificationService: NotificationService,
) {

    suspend fun handle(event: WebSocketRequest, userId: String): WebSocketReply =
        when (event) {
            is SessionRequest -> {
                val sessionId = sessionService.createRequestedSession(event, userId)
                notificationService.notifyAstrologer(
                    astrologerId = event.astrologerId,
                    sessionId = sessionId,
                    userId = userId,
                )
                WebSocketReply.SessionCreated(sessionId = sessionId)
            }

            is SessionResponse -> {
                val session = sessionService.handleSessionResponse(event.sessionId, event.action)

                // Always broadcast session lifecycle events to both parties via notifyBoth —
                // do not send one side only from here (avoids drift with routing-layer replies).
                when (session.status) {
                    SessionStatus.ACTIVE -> {
                        val started = WebSocketReply.SessionStarted(sessionId = session.id)
                        notificationService.notifyBoth(session.userId, session.astrologerId, started)
                        WebSocketReply.Ack(handled = "SESSION_STARTED", sessionId = session.id)
                    }
                    SessionStatus.CANCELLED -> {
                        val update = WebSocketReply.SessionUpdated(
                            sessionId = session.id,
                            status = session.status,
                        )
                        notificationService.notifyBoth(session.userId, session.astrologerId, update)
                        WebSocketReply.Ack(handled = "SESSION_UPDATED", sessionId = session.id)
                    }
                    else -> WebSocketReply.Error(
                        message = "Unexpected session state after response: ${session.status}",
                    )
                }
            }
        }
}
