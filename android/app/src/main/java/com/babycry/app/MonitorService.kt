package com.babycry.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

/**
 * Foreground service that keeps mic capture + ONNX detection alive in the
 * background and on the lock screen. Detection runs on one worker thread:
 * mic -> StreamScorer -> ONNX score -> EventDetector -> local SQLite.
 *
 * A cry event also raises a local notification (default on) that is suppressed
 * during the configured quiet hours.
 */
class MonitorService : Service() {

    private lateinit var db: AppDb
    private var worker: Thread? = null
    private var capturer: AudioCapturer? = null
    private var model: CryModel? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var stopRequested = false
    @Volatile private var notifyEnabled = true
    @Volatile private var quietStart = "22:00"
    @Volatile private var quietEnd = "07:00"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        db = AppDb(this)
        db.ensureBaby()
        val s = db.getSettings()
        notifyEnabled = s.notifyEnabled
        quietStart = s.quietHoursStart
        quietEnd = s.quietHoursEnd
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopRequested = true
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundWithNotification()
        if (worker == null || worker?.isAlive != true) {
            stopRequested = false
            worker = Thread { runLoop() }.also { it.start() }
        }
        return START_STICKY
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val fg = NotificationChannel(
                CHANNEL_ID, getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.notif_channel_desc) }
            nm.createNotificationChannel(fg)

            val alert = NotificationChannel(
                ALERT_CHANNEL_ID, getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_desc)
                enableVibration(true)
                setSound(null, null) // soft: single light vibration, no ring
            }
            nm.createNotificationChannel(alert)
        }
    }

    private fun startForegroundWithNotification() {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "babycry:monitor").also {
            it.acquire(12 * 60 * 60 * 1000L) // cap at 12 h
        }
    }

    private fun maybeNotifyCry(eventId: String, durationSec: Int) {
        if (!notifyEnabled) return
        if (TimeUtils.inQuietHoursNow(quietStart, quietEnd)) return
        val pi = PendingIntent.getActivity(
            this, 1,
            Intent(this, EventDetailActivity::class.java).putExtra(EventDetailActivity.EXTRA_EVENT_ID, eventId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notif_cry_title))
            .setContentText(getString(R.string.notif_cry_text, durationSec))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ALERT_NOTIF_ID, notif)
    }

    private fun saveEvent(e: CryEvent, sessionStart: Long) {
        val startMs = sessionStart + (e.startS * 1000).toLong()
        val endMs = sessionStart + (e.endS * 1000).toLong()
        val id = db.insertAutoEvent(startMs, endMs, (e.durationS * 1000).toInt(),
            e.meanConfidence, e.peakIntensityDb, e.meanIntensityDb)
        if (MonitorState.dismissCurrent) {
            db.recordCorrection(id, "false_positive")
            MonitorState.dismissCurrent = false
        } else {
            maybeNotifyCry(id, e.durationS.toInt())
        }
    }

    private fun runLoop() {
        try {
            val s = db.getSettings()
            val cfg = DetectorConfig(threshold = s.threshold, minDurationS = s.minDurationS, cooldownS = s.cooldownS)
            val m = CryModel(this).also { model = it }
            val cap = AudioCapturer().also { capturer = it }
            if (!cap.start()) {
                MonitorState.lastError = "麦克风启动失败"
                return
            }
            MonitorState.running = true
            MonitorState.lastError = null
            val scorer = StreamScorer(cfg.scoreHopS)
            val detector = EventDetector(cfg)
            val block = FloatArray(2400) // 0.15 s @ 16 kHz
            val sessionStart = System.currentTimeMillis()
            var inserted = 0
            while (!stopRequested && cap.running) {
                val n = cap.read(block)
                if (n <= 0) break
                val samples = if (n == block.size) block else block.copyOf(n)
                for (w in scorer.push(samples)) {
                    val score = m.score(w.window).toDouble()
                    detector.push(w.t, score, w.db)
                    MonitorState.detectorState = detector.state
                    MonitorState.lastScore = score.toFloat()
                    MonitorState.lastDb = w.db
                    val nowCrying = score >= cfg.threshold && w.db >= cfg.energyGateDb
                    if (nowCrying && !MonitorState.crying) MonitorState.cryStartedAtMs = System.currentTimeMillis()
                    MonitorState.crying = nowCrying
                    MonitorState.processedSec = w.t
                    while (inserted < detector.events.size) {
                        val e = detector.events[inserted]
                        saveEvent(e, sessionStart)
                        inserted++
                    }
                }
            }
            detector.finish().let { evs ->
                while (inserted < evs.size) {
                    val e = evs[inserted]
                    saveEvent(e, sessionStart)
                    inserted++
                }
            }
        } catch (t: Throwable) {
            MonitorState.lastError = t.message ?: t.javaClass.simpleName
        } finally {
            MonitorState.running = false
            MonitorState.crying = false
            MonitorState.detectorState = "MONITORING"
            capturer?.stop()
            model?.close()
        }
    }

    override fun onDestroy() {
        stopRequested = true
        worker?.join(1000)
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "babycry_monitor"
        const val ALERT_CHANNEL_ID = "babycry_cry_alert"
        const val NOTIF_ID = 1001
        const val ALERT_NOTIF_ID = 1002
        const val ACTION_STOP = "com.babycry.app.STOP"

        fun start(ctx: Context) {
            val i = Intent(ctx, MonitorService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            val i = Intent(ctx, MonitorService::class.java).apply { action = ACTION_STOP }
            ctx.startService(i)
        }
    }
}
