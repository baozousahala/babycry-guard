package com.babycry.app

// Streaming event state machine, a direct port of src/babycry/detector.py.
// IDLE -> MONITORING -> CANDIDATE -> CRY_ACTIVE -> EVENT_SAVED
class EventDetector(private val cfg: DetectorConfig = DetectorConfig()) {
    var state: String = "MONITORING"
        private set

    val events: MutableList<CryEvent> = mutableListOf()
    private var cur: CryEvent? = null
    private var candStart: Double? = null
    private var lastAbove: Double = 0.0
    private var belowRun: Double = 0.0
    private var cooldownUntil: Double = Double.NEGATIVE_INFINITY
    private var lastT: Double = 0.0
    private var lastClosed: CryEvent? = null
    private var lastClosedEnd: Double? = null

    private fun close(endS: Double) {
        val c = cur
        if (c != null) {
            c.endS = endS
            if (c.durationS >= cfg.minDurationS) {
                events.add(c)
                lastClosed = c
                lastClosedEnd = endS
            } else {
                lastClosed = null
                lastClosedEnd = null
            }
            cur = null
        }
        candStart = null
        belowRun = 0.0
        state = "MONITORING"
        cooldownUntil = endS + cfg.cooldownS
    }

    private fun canMerge(t: Double): Boolean {
        val lc = lastClosed ?: return false
        val lcEnd = lastClosedEnd ?: return false
        if (!cfg.mergeWithinCooldown) return false
        if (t - lcEnd > cfg.cooldownS) return false
        return (t + cfg.scoreHopS - lc.startS) <= cfg.maxEventS
    }

    fun push(t: Double, score: Double, db: Double) {
        val hop = cfg.scoreHopS
        lastT = t
        val above = score >= cfg.threshold && db >= cfg.energyGateDb

        if (state == "MONITORING") {
            if (!above) return
            if (canMerge(t)) {
                val lc = lastClosed!!
                events.remove(lc)
                cur = lc
                lc.reopened += 1
                lastClosed = null
                lastClosedEnd = null
                state = "CRY_ACTIVE"
                lastAbove = t
                belowRun = 0.0
                lc.scores.add(score)
                lc.dbs.add(db)
                lc.endS = t + hop
            } else if (t >= cooldownUntil) {
                state = "CANDIDATE"
                candStart = t
                lastAbove = t
                belowRun = 0.0
                cur = CryEvent(startS = t, endS = t + hop, scores = mutableListOf(score), dbs = mutableListOf(db))
            }
            return
        }

        if (above) {
            lastAbove = t
            belowRun = 0.0
            val c = cur ?: return
            c.scores.add(score)
            c.dbs.add(db)
            c.endS = t + hop
            if (state == "CANDIDATE") {
                val cs = candStart ?: t
                if ((t - cs + hop) >= cfg.minDurationS) state = "CRY_ACTIVE"
            }
            if (c.durationS >= cfg.maxEventS) close(t + hop)
        } else {
            belowRun += hop
            val limit = if (state == "CRY_ACTIVE") cfg.endSilenceS else cfg.dropGraceS
            if (belowRun >= limit) {
                if (state == "CANDIDATE") {
                    cur = null
                    candStart = null
                    belowRun = 0.0
                    state = "MONITORING"
                    cooldownUntil = t + cfg.cooldownS
                } else {
                    close(lastAbove + hop)
                }
            }
        }
    }

    fun finish(): MutableList<CryEvent> {
        if (cur != null) close(lastT + cfg.scoreHopS)
        return events
    }
}
