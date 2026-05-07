package com.vedank.models

import java.util.concurrent.ConcurrentHashMap

/**
 * Single [User] instance per [userId] so wallet and free seconds survive across billing ticks.
 * Swap for DB-backed user load + cache when persistence goes live.
 */
object UserManager {
    private val users = ConcurrentHashMap<String, User>()

    fun getOrCreate(userId: String): User =
        users.computeIfAbsent(userId) {
            User(
                id = userId,
                walletBalance = 0.0,
                freeSecondsRemaining = 0,
            )
        }

    /** Clears in-memory users; for tests only. */
    internal fun clearAllForTests() {
        users.clear()
    }
}
