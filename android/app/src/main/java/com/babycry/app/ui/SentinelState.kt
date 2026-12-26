package com.babycry.app.ui

/**
 * The three production states of the sentinel core.
 * This file is pure Kotlin (no android.* imports) so JVM unit tests can cover it.
 */
enum class SentinelState {
    STANDBY,
    LISTENING,
    ALERT;

    val kicker: String
        get() = when (this) {
            STANDBY -> "STANDBY"
            LISTENING -> "LISTENING"
            ALERT -> "ALERT"
        }

    companion object {
        fun from(running: Boolean, detectorState: String?, crying: Boolean): SentinelState =
            SentinelStateLogic.from(running, detectorState, crying)
    }
}

object SentinelStateLogic {
    /**
     * Single mapping from live monitor state to the visual state.
     * [EventDetector]'s CRY_ACTIVE state includes the minimum-duration debounce,
     * while [crying] remains a fallback for a not-yet-forwarded detector update.
     */
    fun from(running: Boolean, detectorState: String?, crying: Boolean): SentinelState =
        when {
            !running -> SentinelState.STANDBY
            detectorState == "CRY_ACTIVE" || crying -> SentinelState.ALERT
            else -> SentinelState.LISTENING
        }
}
