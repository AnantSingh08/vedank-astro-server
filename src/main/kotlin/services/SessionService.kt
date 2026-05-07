package com.vedank.services

import com.vedank.billing.BillingEngine
import com.vedank.models.SessionAction
import com.vedank.models.SessionStatus
import com.vedank.models.User
import com.vedank.models.UserManager
import com.vedank.models.dto.SessionRequest
import com.vedank.session.Session
import com.vedank.session.SessionManager
import com.vedank.websocket.WebSocketReply
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

class SessionService(
    private val billingEngine: BillingEngine,
    private val notificationService: NotificationService,
) {

    /** Per-session mutex until billing + wallet updates move to DB transactions. */
    private val billingLocks = ConcurrentHashMap<String, Any>()

    private data class BillingTickOutcome(
        val shouldEndForFunds: Boolean,
        val notifyLowBalanceToUserId: String?,
    )

    /** Creates a REQUESTED session from a client request, persists it, returns the new id. */
    fun createRequestedSession(request: SessionRequest, userId: String): String {
        val sessionId = UUID.randomUUID().toString()
        val session = Session(
            id = sessionId,
            userId = userId,
            astrologerId = request.astrologerId,
            status = SessionStatus.REQUESTED,
            mode = request.mode,
        )
        SessionManager.create(session)
        return sessionId
    }

    /**
     * Applies an astrologer's ACCEPT or REJECT decision.
     * Only valid from [SessionStatus.REQUESTED].
     * ACCEPT → ACTIVE + billing starts.
     * REJECT → CANCELLED + billing stopped (idempotent if never started).
     * Only this function may transition session.status for responses — never do it elsewhere.
     */
    fun handleSessionResponse(sessionId: String, action: String): Session {
        val act = SessionAction.parse(action)

        val session = SessionManager.get(sessionId)
            ?: throw IllegalStateException("Session $sessionId not found")

        if (session.status != SessionStatus.REQUESTED) {
            throw IllegalStateException("Invalid state transition: ${session.status} → $act")
        }

        when (act) {
            SessionAction.ACCEPT -> {
                session.status = SessionStatus.ACTIVE
                billingEngine.start(session)
            }
            SessionAction.REJECT -> {
                session.status = SessionStatus.CANCELLED
                billingEngine.stop(sessionId)
            }
        }

        return session
    }

    /**
     * One billing tick: free seconds, fund check, optional LOW_BALANCE, then wallet + [Session.totalCost]
     * in one [synchronized] block. Side-effecting notifications run after the lock.
     */
    suspend fun handleBillingTick(sessionId: String) {
        val sessionPeek = SessionManager.get(sessionId) ?: return
        if (sessionPeek.status != SessionStatus.ACTIVE) return

        val lock = billingLocks.computeIfAbsent(sessionId) { Any() }
        val outcome = synchronized(lock) {
            val session = SessionManager.get(sessionId)
                ?: return@synchronized BillingTickOutcome(shouldEndForFunds = false, notifyLowBalanceToUserId = null)
            if (session.status != SessionStatus.ACTIVE) {
                return@synchronized BillingTickOutcome(shouldEndForFunds = false, notifyLowBalanceToUserId = null)
            }
            if (session.isInGrace) {
                return@synchronized BillingTickOutcome(shouldEndForFunds = false, notifyLowBalanceToUserId = null)
            }

            val user = resolveUserForBilling(session)

            val freeConsumed = min(TICK_SECONDS, user.freeSecondsRemaining).coerceAtLeast(0)
            user.freeSecondsRemaining = (user.freeSecondsRemaining - freeConsumed).coerceAtLeast(0)

            val billableSeconds = (TICK_SECONDS - freeConsumed).coerceAtLeast(0)
            val amountDue = (billableSeconds / TICK_SECONDS.toDouble()) * session.pricePer10Sec

            if (shouldEndForInsufficientFunds(user, amountDue)) {
                println(
                    "Billing: [${session.id}] due=$amountDue, " +
                        "wallet=${user.walletBalance}, total=${session.totalCost}, " +
                        "freeRemaining=${user.freeSecondsRemaining}",
                )
                return@synchronized BillingTickOutcome(shouldEndForFunds = true, notifyLowBalanceToUserId = null)
            }

            var notifyUserId: String? = null
            if (!session.lowBalanceWarningSent && user.walletBalance <= session.pricePer10Sec) {
                session.lowBalanceWarningSent = true
                notifyUserId = session.userId
            }

            user.walletBalance = (user.walletBalance - amountDue).coerceAtLeast(0.0)
            session.totalCost = (session.totalCost + amountDue).coerceAtLeast(0.0)

            println(
                "Billing: [${session.id}] due=$amountDue, " +
                    "wallet=${user.walletBalance}, total=${session.totalCost}, " +
                    "freeRemaining=${user.freeSecondsRemaining}",
            )

            BillingTickOutcome(shouldEndForFunds = false, notifyLowBalanceToUserId = notifyUserId)
        }

        val userIdForLowBalance = outcome.notifyLowBalanceToUserId
        if (userIdForLowBalance != null) {
            notificationService.notifyConnection(
                userIdForLowBalance,
                WebSocketReply.LowBalance(sessionId = sessionId),
            )
        }

        if (outcome.shouldEndForFunds) {
            handleLowBalance(sessionId)
        }
    }

    private fun resolveUserForBilling(session: Session): User =
        UserManager.getOrCreate(session.userId)

    private fun shouldEndForInsufficientFunds(user: User, amountDue: Double): Boolean =
        amountDue - user.walletBalance > EPSILON_WALLET

    /**
     * Wallet-driven path: end session and notify both parties.
     * Sole entry for [endSession] + [WebSocketReply.SessionEnded] from billing insufficiency.
     */
    suspend fun handleLowBalance(sessionId: String) {
        val session = SessionManager.get(sessionId) ?: return
        val userId = session.userId
        val astrologerId = session.astrologerId

        endSession(sessionId)

        notificationService.notifyBoth(
            userId,
            astrologerId,
            WebSocketReply.SessionEnded(sessionId = sessionId),
        )
    }

    /**
     * Ends a session and stops billing. Idempotent and safe under concurrent calls.
     * Only terminal sessions from [SessionStatus.ACTIVE] or [SessionStatus.CANCELLED] are ended here
     * (avoids ending a REQUESTED session from background billing by mistake).
     */
    fun endSession(sessionId: String) {
        val session = SessionManager.get(sessionId) ?: return
        if (session.status == SessionStatus.ENDED) return

        if (session.status != SessionStatus.ACTIVE && session.status != SessionStatus.CANCELLED) {
            println("endSession: ignored non-terminal state ${session.status} for $sessionId")
            return
        }

        session.status = SessionStatus.ENDED
        billingEngine.stop(sessionId)
        billingLocks.remove(sessionId)
    }

    private companion object {
        const val TICK_SECONDS = 10
        const val EPSILON_WALLET = 1e-6
    }
}
