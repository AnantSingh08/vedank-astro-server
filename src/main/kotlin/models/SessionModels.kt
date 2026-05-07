package com.vedank.models

import kotlinx.serialization.Serializable

@Serializable
enum class SessionStatus {
    REQUESTED,
    ACCEPTED,
    ACTIVE,
    ENDED,
    CANCELLED,
}

@Serializable
enum class SessionMode {
    CHAT,
    CALL,
}