package be.veelvoer.slope.service

import be.veelvoer.slope.data.Repo
import be.veelvoer.slope.domain.*
import be.veelvoer.slope.domain.classify.ActivityClassifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Extra per-second sensor data that is not part of classification. */
data class Extras(val gForce: Float = 1f, val airMs: Int = 0, val jumps: Int = 0, val turns: Int = 0,
                  val battery: Int = -1, val hr: Int = 0, val rawSpeed: Float = 0f, val accuracy: Float = -1f)

data class Live(
    val recording: Boolean = false, val paused: Boolean = false, val demo: Boolean = false,
    val sessionId: Long = 0, val startMs: Long = 0, val nowMs: Long = 0,
    val state: ActivityState = ActivityState.PAUSE, val confidence: Float = 0f, val rawState: ActivityState = ActivityState.PAUSE,
    val speedMps: Float = 0f, val altM: Double = 0.0, val verticalSpeed: Float = 0f, val vibration: Float = 0f,
    val topSpeedMps: Float = 0f, val runs: Int = 0, val descentM: Double = 0.0, val distanceM: Double = 0.0,
    val gpsOk: Boolean = true, val battery: Int = -1, val points: Int = 0,
    val rawSpeedMps: Float = 0f, val gpsAccuracyM: Float = -1f,
    val newTopSpeed: Float = 0f, // set when a new top speed is reached (voice)
    val trail: List<TrackPoint> = emptyList(), // recent points for the live map
    val lat: Double = 0.0, val lon: Double = 0.0,
)

/** Receives 1 Hz samples from the real sensors or from the demo player, classifies and persists them. */
@Singleton
class RecorderEngine @Inject constructor(private val repo: Repo) {
    private val _live = MutableStateFlow(Live())
    val live: StateFlow<Live> = _live.asObjectState()
    private fun <T> MutableStateFlow<T>.asObjectState() = asStateFlow()

    private var classifier = ActivityClassifier()
    private val buffer = ArrayList<TrackPoint>()
    private var lastRideState = ActivityState.PAUSE
    private var lastAlt = Double.NaN
    private var dist = 0.0; private var desc = 0.0
    private var lastLat = 0.0; private var lastLon = 0.0
    private var top = 0f; private var runs = 0
    private var count = 0
    private val trail = ArrayDeque<TrackPoint>()
    private var descRef = Double.NaN
    /** Vertical drop with a 1.5 m deadband so altitude noise is not summed as descent. */
    private fun descend(riding: Boolean, alt: Double) {
        if (descRef.isNaN() || !riding) { descRef = alt; return }
        if (alt < descRef - 1.5) { desc += descRef - alt; descRef = alt } else if (alt > descRef) descRef = alt
    }

    suspend fun begin(sessionId: Long, startMs: Long, demo: Boolean, resume: Boolean) {
        classifier = ActivityClassifier(); buffer.clear(); trail.clear()
        dist = 0.0; desc = 0.0; top = 0f; runs = 0; count = 0; lastAlt = Double.NaN; descRef = Double.NaN; lastRideState = ActivityState.PAUSE
        if (resume) { // rebuild live totals from stored points after a crash / process death
            val pts = repo.allPointsOf(sessionId)
            pts.forEach { p ->
                descend(p.state == ActivityState.RIDE, p.altM)
                if (p.state == ActivityState.RIDE && lastRideState != ActivityState.RIDE) runs++
                lastRideState = p.state; lastAlt = p.altM
                if (p.lat != 0.0) { if (lastLat != 0.0) dist += be.veelvoer.slope.domain.stats.Geo.distM(lastLat, lastLon, p.lat, p.lon); lastLat = p.lat; lastLon = p.lon }
                if (p.state == ActivityState.RIDE) top = maxOf(top, p.speedMps); count++
            }
        }
        _live.value = Live(recording = true, demo = demo, sessionId = sessionId, startMs = startMs, nowMs = startMs,
            topSpeedMps = top, runs = runs, descentM = desc, distanceM = dist, points = count)
    }

    suspend fun onSample(s: SensorSample, x: Extras) {
        val l = _live.value
        if (!l.recording || l.paused) return
        val k = classifier.update(s)
        val alt = s.altitudeM ?: (if (lastAlt.isNaN()) 0.0 else lastAlt)
        val p = TrackPoint(s.timeMs, s.lat, s.lon, alt, s.speedMps ?: 0f, s.vibration, x.gForce, k.state, k.confidence,
            s.speedMps != null, x.airMs, x.jumps, x.turns, x.battery, x.hr)
        buffer += p; count++
        if (p.gpsValid && p.lat != 0.0) { trail.addLast(p); if (trail.size > 900) trail.removeFirst() }
        if (k.state == ActivityState.RIDE && lastRideState != ActivityState.RIDE) runs++
        descend(k.state == ActivityState.RIDE, alt)
        lastRideState = k.state; lastAlt = alt
        if (s.lat != 0.0) {
            if (lastLat != 0.0) { val d = be.veelvoer.slope.domain.stats.Geo.distM(lastLat, lastLon, s.lat, s.lon); if (d < 300 && (s.speedMps ?: 0f) >= 0.7f) dist += d }
            lastLat = s.lat; lastLon = s.lon
        }
        var newTop = 0f
        if (k.state == ActivityState.RIDE && p.speedMps > top) { if (top > 0f && p.speedMps - top > 0.5f && k.state == ActivityState.RIDE) newTop = p.speedMps; top = p.speedMps }
        _live.update { it.copy(nowMs = s.timeMs, state = k.state, confidence = k.confidence, rawState = k.raw,
            speedMps = s.speedMps ?: 0f, rawSpeedMps = x.rawSpeed, gpsAccuracyM = x.accuracy, altM = alt, verticalSpeed = classifier.verticalSpeed, vibration = s.vibration,
            topSpeedMps = top, runs = runs, descentM = desc, distanceM = dist, gpsOk = s.speedMps != null,
            battery = x.battery, points = count, newTopSpeed = newTop, trail = trail.toList(),
            lat = if (s.lat != 0.0) s.lat else it.lat, lon = if (s.lon != 0.0) s.lon else it.lon) }
        if (buffer.size >= 20) flush(l.sessionId)
    }

    suspend fun flush(sessionId: Long = _live.value.sessionId) {
        if (buffer.isEmpty()) return
        val b = ArrayList(buffer); buffer.clear()
        repo.addPoints(sessionId, b)
    }

    fun setPaused(p: Boolean) = _live.update { it.copy(paused = p) }

    suspend fun end(endMs: Long): Long {
        val id = _live.value.sessionId
        flush(id)
        repo.finalise(id, end = endMs, active = false)
        _live.value = Live()
        return id
    }
}
