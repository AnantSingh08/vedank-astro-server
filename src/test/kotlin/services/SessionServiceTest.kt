package com.vedank.services

import com.vedank.billing.BillingEngine
import com.vedank.models.SessionMode
import com.vedank.models.SessionStatus
import com.vedank.models.UserManager
import com.vedank.models.dto.SessionRequest
import com.vedank.session.SessionManager
import com.vedank.websocket.WebSocketReply
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private class RecordingNotificationService(
    json: Json,
) : NotificationService(json) {
    val connectionEvents = mutableListOf<Pair<String, WebSocketReply>>()

    override suspend fun notifyConnection(connectionId: String, reply: WebSocketReply) {
        connectionEvents.add(connectionId to reply)
    }
}

class SessionServiceTest {

    private val userIdSeq = AtomicInteger(0)

    private val json = Json {
        ignoreUnknownKeys = true
        classDiscriminator = "type"
    }

    private fun createService(notificationService: NotificationService = NotificationService(json)): SessionService {
        lateinit var sessionService: SessionService
        val billingEngine = BillingEngine(sessionService = { sessionService })
        sessionService = SessionService(billingEngine, notificationService)
        return sessionService
    }

    private val service = createService()

    @BeforeTest
    fun cleanUserStore() {
        UserManager.clearAllForTests()
    }

    private fun createSession(svc: SessionService = service): String =
        svc.createRequestedSession(
            SessionRequest(astrologerId = "astro-1", mode = SessionMode.CHAT),
            userId = "user-${userIdSeq.incrementAndGet()}",
        )

    @Test
    fun `ACCEPT transitions session to ACTIVE`() {
        val sessionId = createSession()
        val session = service.handleSessionResponse(sessionId, "ACCEPT")
        assertEquals(SessionStatus.ACTIVE, session.status)
    }

    @Test
    fun `ACCEPT is normalized trim and case`() {
        val sessionId = createSession()
        val session = service.handleSessionResponse(sessionId, "  accept  ")
        assertEquals(SessionStatus.ACTIVE, session.status)
    }

    @Test
    fun `REJECT transitions session to CANCELLED`() {
        val sessionId = createSession()
        val session = service.handleSessionResponse(sessionId, "REJECT")
        assertEquals(SessionStatus.CANCELLED, session.status)
    }

    @Test
    fun `unknown action throws IllegalArgumentException`() {
        val sessionId = createSession()
        assertFailsWith<IllegalArgumentException> {
            service.handleSessionResponse(sessionId, "MAYBE")
        }
    }

    @Test
    fun `missing sessionId throws IllegalStateException`() {
        assertFailsWith<IllegalStateException> {
            service.handleSessionResponse("does-not-exist", "ACCEPT")
        }
    }

    @Test
    fun `returned session carries correct userId and astrologerId`() {
        val sessionId = createSession()
        val requestedUserId = SessionManager.get(sessionId)!!.userId
        val session = service.handleSessionResponse(sessionId, "ACCEPT")
        assertEquals(requestedUserId, session.userId)
        assertEquals("astro-1", session.astrologerId)
    }

    @Test
    fun `second ACCEPT throws invalid state transition`() {
        val sessionId = createSession()
        service.handleSessionResponse(sessionId, "ACCEPT")
        assertFailsWith<IllegalStateException> {
            service.handleSessionResponse(sessionId, "ACCEPT")
        }
    }

    @Test
    fun `handleBillingTick accumulates totalCost from wallet`() = runBlocking {
        val sessionId = createSession()
        val userId = SessionManager.get(sessionId)!!.userId
        service.handleSessionResponse(sessionId, "ACCEPT")
        UserManager.getOrCreate(userId).walletBalance = 100.0
        service.handleBillingTick(sessionId)
        service.handleBillingTick(sessionId)
        assertEquals(20.0, SessionManager.get(sessionId)!!.totalCost)
        assertEquals(80.0, UserManager.getOrCreate(userId).walletBalance)
    }

    @Test
    fun `handleBillingTick ignores non-ACTIVE`() = runBlocking {
        val sessionId = createSession()
        service.handleBillingTick(sessionId)
        assertEquals(0.0, SessionManager.get(sessionId)!!.totalCost)
    }

    @Test
    fun `free seconds clamp consumes partial tick and charges remainder`() = runBlocking {
        val sessionId = createSession()
        val userId = SessionManager.get(sessionId)!!.userId
        service.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        user.freeSecondsRemaining = 5
        user.walletBalance = 100.0
        service.handleBillingTick(sessionId)
        assertEquals(0, user.freeSecondsRemaining)
        assertEquals(95.0, user.walletBalance)
        assertEquals(5.0, SessionManager.get(sessionId)!!.totalCost)
    }

    @Test
    fun `LOW_BALANCE sent once when wallet equals pricePer10Sec`() = runBlocking {
        val recording = RecordingNotificationService(json)
        val svc = createService(recording)
        val sessionId = createSession(svc)
        val session = SessionManager.get(sessionId)!!
        val userId = session.userId
        val price = session.pricePer10Sec
        svc.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        user.walletBalance = price
        user.freeSecondsRemaining = 10

        svc.handleBillingTick(sessionId)
        assertEquals(1, recording.connectionEvents.count { it.second is WebSocketReply.LowBalance })
        val low = recording.connectionEvents.first { it.second is WebSocketReply.LowBalance }
        assertEquals(userId, low.first)
        assertEquals(sessionId, (low.second as WebSocketReply.LowBalance).sessionId)

        svc.handleBillingTick(sessionId)
        assertEquals(1, recording.connectionEvents.count { it.second is WebSocketReply.LowBalance })
    }

    @Test
    fun `LOW_BALANCE when wallet equals price and no free time fires then full charge applies`() = runBlocking {
        val recording = RecordingNotificationService(json)
        val svc = createService(recording)
        val sessionId = createSession(svc)
        val session = SessionManager.get(sessionId)!!
        val userId = session.userId
        val price = session.pricePer10Sec
        svc.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        user.walletBalance = price
        user.freeSecondsRemaining = 0

        svc.handleBillingTick(sessionId)
        assertEquals(1, recording.connectionEvents.count { it.second is WebSocketReply.LowBalance })
        assertEquals(0.0, user.walletBalance, absoluteTolerance = 1e-12)
        assertEquals(price, SessionManager.get(sessionId)!!.totalCost)
    }

    @Test
    fun `insufficient funds uses epsilon amountDue minus wallet greater than epsilon`() = runBlocking {
        val sessionId = createSession()
        val userId = SessionManager.get(sessionId)!!.userId
        service.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        SessionManager.get(sessionId)!!.pricePer10Sec = 10.0
        user.freeSecondsRemaining = 0
        user.walletBalance = 10.0 - 2e-6

        service.handleBillingTick(sessionId)
        assertEquals(SessionStatus.ENDED, SessionManager.get(sessionId)!!.status)
    }

    @Test
    fun `wallet within epsilon of amountDue still pays without ending`() = runBlocking {
        val sessionId = createSession()
        val userId = SessionManager.get(sessionId)!!.userId
        service.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        SessionManager.get(sessionId)!!.pricePer10Sec = 10.0
        user.freeSecondsRemaining = 0
        user.walletBalance = 10.0 - 5e-7

        service.handleBillingTick(sessionId)
        assertEquals(SessionStatus.ACTIVE, SessionManager.get(sessionId)!!.status)
        assertEquals(10.0, SessionManager.get(sessionId)!!.totalCost)
        assertTrue(kotlin.math.abs(user.walletBalance) < 1e-8)
    }

    @Test
    fun `insufficient funds ends session without duplicate LOW_BALANCE spam`() = runBlocking {
        val recording = RecordingNotificationService(json)
        val svc = createService(recording)
        val sessionId = createSession(svc)
        val userId = SessionManager.get(sessionId)!!.userId
        svc.handleSessionResponse(sessionId, "ACCEPT")
        UserManager.getOrCreate(userId).walletBalance = 0.0

        svc.handleBillingTick(sessionId)
        assertEquals(SessionStatus.ENDED, SessionManager.get(sessionId)!!.status)
        assertEquals(0, recording.connectionEvents.count { it.second is WebSocketReply.LowBalance })
    }

    @Test
    fun `wallet and totalCost move together on paid tick`() = runBlocking {
        val sessionId = createSession()
        val userId = SessionManager.get(sessionId)!!.userId
        service.handleSessionResponse(sessionId, "ACCEPT")
        val user = UserManager.getOrCreate(userId)
        user.walletBalance = 50.0
        val beforeWallet = user.walletBalance
        val beforeCost = SessionManager.get(sessionId)!!.totalCost
        service.handleBillingTick(sessionId)
        val deltaWallet = beforeWallet - user.walletBalance
        val deltaCost = SessionManager.get(sessionId)!!.totalCost - beforeCost
        assertEquals(deltaWallet, deltaCost)
        assertEquals(10.0, deltaCost)
    }

    @Test
    fun `handleLowBalance ends session`() = runBlocking {
        val sessionId = createSession()
        service.handleSessionResponse(sessionId, "ACCEPT")
        service.handleLowBalance(sessionId)
        assertEquals(SessionStatus.ENDED, SessionManager.get(sessionId)!!.status)
    }

    @Test
    fun `endSession sets ENDED from ACTIVE and is no-op for unknown id`() {
        val sessionId = createSession()
        service.handleSessionResponse(sessionId, "ACCEPT")
        service.endSession(sessionId)
        val session = SessionManager.get(sessionId)
        assertEquals(SessionStatus.ENDED, session!!.status)
        service.endSession("missing-id")
    }

    @Test
    fun `endSession sets ENDED from CANCELLED`() {
        val sessionId = createSession()
        service.handleSessionResponse(sessionId, "REJECT")
        service.endSession(sessionId)
        assertEquals(SessionStatus.ENDED, SessionManager.get(sessionId)!!.status)
    }

    @Test
    fun `endSession ignores REQUESTED session`() {
        val sessionId = createSession()
        service.endSession(sessionId)
        assertEquals(SessionStatus.REQUESTED, SessionManager.get(sessionId)!!.status)
    }

    @Test
    fun `endSession is idempotent`() {
        val sessionId = createSession()
        service.handleSessionResponse(sessionId, "ACCEPT")
        service.endSession(sessionId)
        service.endSession(sessionId)
        assertEquals(SessionStatus.ENDED, SessionManager.get(sessionId)!!.status)
    }
}
