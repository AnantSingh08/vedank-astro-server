package com.vedank.session

import com.vedank.models.*

data class Session(
    val id: String,
    val userId: String,
    val astrologerId: String,
    var status: SessionStatus,
    var mode: SessionMode,
    var totalCost: Double = 0.0,
    var isInGrace: Boolean = false,
    /** Charged rate per billing tick (10s); wallet logic will consume this next. */
    var pricePer10Sec: Double = 10.0,
    /** LOW_BALANCE pre-warning sent at most once per session (set under billing lock). */
    var lowBalanceWarningSent: Boolean = false,
)
