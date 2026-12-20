package be.veelvoer.slope.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import be.veelvoer.slope.MainActivity
import be.veelvoer.slope.R
import be.veelvoer.slope.data.Repo
import be.veelvoer.slope.data.SettingsRepo
import be.veelvoer.slope.domain.ActivityState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class RecordingService : Service() {
    @Inject lateinit var engine: RecorderEngine
    @Inject lateinit var repo: Repo
    @Inject lateinit var settingsRepo: SettingsRepo
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var hub: SensorHub? = null
    private var job: Job? = null
    private var announcer: Announcer? = null
    private var wake: PowerManager.WakeLock? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        startForeground(NOTIF_ID, notification("…", ""), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        when (intent?.action) {
            ACTION_PAUSE -> { engine.setPaused(true); refresh() }
            ACTION_RESUME -> { engine.setPaused(false); refresh() }
            ACTION_STOP -> { stopRecording(); return START_NOT_STICKY }
            else -> if (job == null) startRecording()
        }
        return START_STICKY // restarted by the system after process death -> startRecording resumes the active session
    }

    private fun startRecording() {
        job = scope.launch {
            val settings = settingsRepo.flow.first()
            val active = repo.activeSession()
            val now = System.currentTimeMillis()
            val resume = active != null && !active.demo
            val sid = if (resume) active!!.id else repo.createSession(now, false)
            engine.begin(sid, active?.startMs?.takeIf { resume } ?: now, demo = false, resume = resume)
            val h = SensorHub(this@RecordingService).also { hub = it; it.start(if (settings.lowPower) 3000L else 1000L) }
            if (settings.voice) announcer = Announcer(this@RecordingService)
            wake = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "slope:rec").apply { acquire(settings.maxRecordHours * 3600_000L) }
            var warned = false
            var lastState = ActivityState.PAUSE
            while (isActive) {
                delay(1000)
                val t = System.currentTimeMillis()
                val (s, x) = h.snapshot(t)
                engine.onSample(s, x)
                val l = engine.live.value
                // adaptive GPS interval
                if (!settings.lowPower && l.state != lastState) {
                    h.stop(); h.start(if (l.state == ActivityState.PAUSE) 3000L else 1000L); lastState = l.state
                }
                if (l.newTopSpeed > 0f && announcer != null) {
                    val imp = settings.imperial
                    val v = (l.newTopSpeed * (if (imp) 2.23694f else 3.6f)).roundToInt()
                    announcer?.say(getString(R.string.voice_top_speed, v, getString(if (imp) R.string.unit_mph else R.string.unit_kmh)))
                }
                if (!warned && x.battery in 0..15) { warned = true; notifyAlert(getString(R.string.battery_warning)) }
                // guard against recording forever
                if (t - l.startMs > settings.maxRecordHours * 3600_000L) { stopRecording(); return@launch }
                if (l.points % 5 == 0) refresh()
            }
        }
    }

    private fun stopRecording() {
        scope.launch {
            job?.cancelAndJoin(); job = null
            hub?.stop(); hub = null
            announcer?.shutdown(); announcer = null
            wake?.takeIf { it.isHeld }?.release()
            if (engine.live.value.recording) engine.end(System.currentTimeMillis())
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
    }

    private fun refresh() {
        val l = engine.live.value
        val imp = runBlocking { settingsRepo.flow.first().imperial }
        val v = (l.speedMps * (if (imp) 2.23694f else 3.6f)).roundToInt()
        val unit = getString(if (imp) R.string.unit_mph else R.string.unit_kmh)
        val st = getString(when (l.state) { ActivityState.LIFT -> R.string.state_lift; ActivityState.PAUSE -> R.string.state_pause; ActivityState.RIDE -> R.string.state_ride })
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID,
            notification("$v $unit · $st", getString(R.string.notif_runs, l.runs) + if (l.paused) " · " + getString(R.string.paused) else ""))
    }

    private fun pi(action: String, code: Int) = PendingIntent.getService(this, code,
        Intent(this, RecordingService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun notification(title: String, text: String): Notification {
        val paused = engine.live.value.paused
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .addAction(0, getString(if (paused) R.string.resume else R.string.pause), pi(if (paused) ACTION_RESUME else ACTION_PAUSE, 1))
            .addAction(0, getString(R.string.stop), pi(ACTION_STOP, 2)).build()
    }

    private fun notifyAlert(text: String) {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID + 1,
            NotificationCompat.Builder(this, CH_ALERT).setSmallIcon(R.drawable.ic_notif).setContentTitle(getString(R.string.app_name))
                .setContentText(text).setAutoCancel(true).build())
    }

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH, getString(R.string.channel_rec), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, getString(R.string.channel_alert), NotificationManager.IMPORTANCE_DEFAULT))
    }

    override fun onDestroy() { scope.cancel(); hub?.stop(); super.onDestroy() }

    companion object {
        const val CH = "recording"; const val CH_ALERT = "alerts"; const val NOTIF_ID = 42
        const val ACTION_PAUSE = "slope.PAUSE"; const val ACTION_RESUME = "slope.RESUME"; const val ACTION_STOP = "slope.STOP"
        fun start(c: Context) = c.startForegroundService(Intent(c, RecordingService::class.java))
        fun stop(c: Context) = c.startService(Intent(c, RecordingService::class.java).setAction(ACTION_STOP))
        fun pause(c: Context, p: Boolean) = c.startService(Intent(c, RecordingService::class.java).setAction(if (p) ACTION_PAUSE else ACTION_RESUME))
    }
}
