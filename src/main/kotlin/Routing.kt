package com.vedank

import com.vedank.billing.BillingEngine
import com.vedank.models.dto.WebSocketRequest
import com.vedank.services.NotificationService
import com.vedank.services.SessionService
import com.vedank.websocket.ConnectionManager
import com.vedank.websocket.WebSocketEventHandler
import com.vedank.websocket.WebSocketReply
import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun Application.configureRouting() {

    val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    val notificationService = NotificationService(json)

    lateinit var sessionService: SessionService
    val billingEngine = BillingEngine(sessionService = { sessionService })
    sessionService = SessionService(billingEngine, notificationService)

    val handler = WebSocketEventHandler(sessionService, notificationService)

    routing {

        get("/") {
            call.respondText("Hello, World!")
        }

        webSocket("/ws/session") {

            val userId = call.parameters["userId"]
            if (userId == null) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "userId query param required"))
                return@webSocket
            }

            ConnectionManager.addConnection(userId, this)
            println("CONNECTED: $userId")

            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val text = frame.readText()
                        println("[$userId] RAW: $text")

                        try {
                            val event = json.decodeFromString<WebSocketRequest>(text)
                            val reply = handler.handle(event, userId)
                            send(json.encodeToString<WebSocketReply>(reply))
                        } catch (e: Exception) {
                            e.printStackTrace()
                            val error = WebSocketReply.Error(message = e.message ?: "Unknown error")
                            send(json.encodeToString<WebSocketReply>(error))
                        }
                    }
                }
            } finally {
                ConnectionManager.removeConnection(userId)
                println("DISCONNECTED: $userId")
            }
        }

        get("/json/kotlinx-serialization") {
            call.respond(mapOf("hello" to "world"))
        }
    }
}
