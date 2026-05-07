package com.vedank.models

/**
 * In-memory billing identity for MVP; wallet fields mutate on the same instance from [UserManager].
 * Replace with persisted user + cache when going live.
 */
class User(
    val id: String,
    var walletBalance: Double = 0.0,
    var freeSecondsRemaining: Int = 0,
)
