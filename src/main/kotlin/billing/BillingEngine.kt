package com.vedank.billing

import com.vedank.models.SessionStatus
import com.vedank.services.SessionService
import com.vedank.session.Session
import com.vedank.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Time + trigger only: periodic tick delegates all business rules to [SessionService].
 * [sessionService] is a provider to break the construction cycle with [SessionService].
 *
 * [start] is only invoked from [SessionService] after routing constructs the service graph —
 * no extra lateinit guards (avoids racy / misleading “defence” against impossible wiring).
 */
class BillingEngine(
    private val sessionService: () -> SessionService,
) {

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val jobs = ConcurrentHashMap<String, Job>()

    /**
     * Starts billing for [session.id] if not already running.
     * [computeIfAbsent] is atomic — two concurrent [start] calls cannot spawn duplicate loops.
     */
    fun start(session: Session) {
        @Suppress("UNUSED_VARIABLE")
        val job = jobs.computeIfAbsent(session.id) {
            scope.launch {
                val sessionId = session.id
                val service = sessionService()
                try {
                    println("BillingEngine: started for session $sessionId")

                    while (true) {
                        delay(TICK_INTERVAL_MS)

                        val latest = SessionManager.get(sessionId) ?: break
                        if (latest.status != SessionStatus.ACTIVE) break

                        if (latest.isInGrace) {
                            println("BillingEngine: [$sessionId] in grace period — skipping tick")
                            continue
                        }

                        service.handleBillingTick(sessionId)
                    }
                } finally {
                    jobs.remove(sessionId)
                    println("BillingEngine: stopped for session $sessionId")
                }
            }
        }
    }

    /** Idempotent: no-op if no job was registered for [sessionId]. */
    fun stop(sessionId: String) {
        jobs.remove(sessionId)?.cancel()
    }

    private companion object {
        const val TICK_INTERVAL_MS = 10_000L
    }
}
