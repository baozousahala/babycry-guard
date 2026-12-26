package com.babycry.app

/** Shared live state the UI polls; the service updates it as it processes audio. */
object MonitorState {
    @Volatile var running = false
    @Volatile var lastScore = 0f
    @Volatile var lastDb = 0.0
    @Volatile var crying = false
    @Volatile var cryStartedAtMs = 0L
    @Volatile var dismissCurrent = false
    @Volatile var processedSec = 0.0
    @Volatile var lastError: String? = null
    @Volatile var detectorState: String = "MONITORING"
}
