package com.vedank.models

/** Typed astrologer decision on a pending session — wire values are ACCEPT / REJECT. */
enum class SessionAction {
    ACCEPT,
    REJECT,
    ;

    companion object {
        fun parse(raw: String): SessionAction {
            val normalized = raw.trim().uppercase()
            return try {
                valueOf(normalized)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Unknown SESSION_RESPONSE action: $raw")
            }
        }
    }
}
