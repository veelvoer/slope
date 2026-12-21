package be.veelvoer.slope.domain.classify

import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.Classification
import be.veelvoer.slope.domain.SensorSample
import kotlin.math.abs
import kotlin.math.max

/** Tunable thresholds (SI units). */
data class ClassifierConfig(
    val speedAlpha: Float = 0.6f, // input is already Kalman-filtered; keep the classifier responsive
    val vzWindowMs: Long = 10_000,
    val vibAlpha: Float = 0.2f,
    val pauseSpeed: Float = 0.7f,        // below = standing
    val rideEnterSpeed: Float = 2.0f,    // m/s to start a ride
    val rideKeepSpeed: Float = 0.9f,     // flat sections / traverses while riding
    val rideVib: Float = 0.9f,           // board vibration threshold
    val freeRideSpeed: Float = 9f,       // faster than any lift
    val descendVz: Float = -0.35f,
    val ascendVz: Float = 0.35f,
    val walkMaxSpeed: Float = 2.0f,      // walking uphill is slower than lifts
    val walkVib: Float = 2.2f,
    val liftMaxSpeed: Float = 9f,
    val enterLiftMs: Long = 12_000,
    val enterRideMs: Long = 4_000,
    val enterPauseMs: Long = 6_000,
    val rideToPauseMs: Long = 8_000,
    val dropoutMs: Long = 6_000,
)

/**
 * Streaming 3-state classifier (LIFT / PAUSE / RIDE) with EMA smoothing,
 * a barometric vertical speed estimate, per-state dwell times (hysteresis)
 * and GPS dropout handling (falls back to altitude + vibration).
 */
class ActivityClassifier(private val c: ClassifierConfig = ClassifierConfig()) {
    var state = ActivityState.PAUSE
        private set
    private var speed: Float? = null
    private var vib = 0f
    private var lastGpsMs = Long.MIN_VALUE
    private val alts = ArrayDeque<Pair<Long, Double>>()
    private var cand = ActivityState.PAUSE
    private var candSince = 0L
    private var started = false

    fun reset() {
        state = ActivityState.PAUSE; speed = null; vib = 0f; lastGpsMs = Long.MIN_VALUE
        alts.clear(); started = false
    }

    val verticalSpeed: Float get() = vz()
    val smoothedSpeed: Float get() = speed ?: 0f

    private fun vz(): Float {
        if (alts.size < 3) return 0f
        // least squares slope over window
        val t0 = alts.first().first
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        val n = alts.size
        for ((t, a) in alts) { val x = (t - t0) / 1000.0; sx += x; sy += a; sxx += x * x; sxy += x * a }
        val d = n * sxx - sx * sx
        return if (abs(d) < 1e-9) 0f else ((n * sxy - sx * sy) / d).toFloat()
    }

    fun update(s: SensorSample): Classification {
        if (!started) { started = true; cand = state; candSince = s.timeMs }
        s.altitudeM?.let {
            alts.addLast(s.timeMs to it)
            while (alts.isNotEmpty() && s.timeMs - alts.first().first > c.vzWindowMs) alts.removeFirst()
        }
        vib += c.vibAlpha * (s.vibration - vib)
        val gpsOk = s.speedMps != null
        if (gpsOk) {
            lastGpsMs = s.timeMs
            speed = speed?.let { it + c.speedAlpha * (s.speedMps!! - it) } ?: s.speedMps
        }
        val dropout = !gpsOk && (lastGpsMs == Long.MIN_VALUE || s.timeMs - lastGpsMs > c.dropoutMs)
        val v = vz()
        val sp = speed ?: 0f
        val (raw, conf) = if (dropout) rawNoGps(v) else rawWithGps(sp, v)

        if (raw != cand) { cand = raw; candSince = s.timeMs }
        val need = when {
            raw == state -> 0L
            raw == ActivityState.LIFT -> c.enterLiftMs
            raw == ActivityState.RIDE -> c.enterRideMs
            state == ActivityState.RIDE -> c.rideToPauseMs
            else -> c.enterPauseMs
        }
        if (raw != state && s.timeMs - candSince >= need) state = raw
        val shown = if (raw == state) conf else conf * 0.5f
        return Classification(state, shown.coerceIn(0f, 1f), raw)
    }

    private fun rawWithGps(sp: Float, v: Float): Pair<ActivityState, Float> {
        val vibrating = vib > c.rideVib
        // 1. definitely fast -> ride
        if (sp > c.freeRideSpeed && v < 0.5f) return ActivityState.RIDE to 0.9f
        // 2. ascending
        if (v > c.ascendVz) {
            val walking = sp < c.walkMaxSpeed && vib > c.walkVib
            if (walking || sp < c.pauseSpeed) return ActivityState.PAUSE to 0.7f
            if (sp <= c.liftMaxSpeed && vib < c.walkVib) {
                return ActivityState.LIFT to (0.55f + (v - c.ascendVz).coerceAtMost(0.4f)).coerceAtMost(0.95f)
            }
            return ActivityState.PAUSE to 0.4f
        }
        // 3. standing
        if (sp < c.pauseSpeed) return ActivityState.PAUSE to (0.9f - sp / 2).coerceIn(0.5f, 0.95f)
        // 4. descending / flat moving
        val ridingNow = state == ActivityState.RIDE
        if (v < c.descendVz && sp >= c.rideEnterSpeed && vibrating) {
            return ActivityState.RIDE to (0.6f + (sp / 20f)).coerceAtMost(0.97f)
        }
        // keep riding on flats/traverses and slow bits
        if (ridingNow && sp >= c.rideKeepSpeed && v < c.ascendVz && (vibrating || sp >= 3f)) return ActivityState.RIDE to 0.6f
        // descending quietly (gondola down / lift down) = not a ride
        if (v < c.descendVz && !vibrating) return ActivityState.PAUSE to 0.55f
        // smooth, quiet, steady movement that is not a descent = flat part of a lift (chair, gondola, T-bar, belt)
        if (!vibrating && v >= c.descendVz && sp >= (if (state == ActivityState.LIFT) 1.0f else 2.5f) && sp <= c.liftMaxSpeed) {
            return ActivityState.LIFT to 0.55f
        }
        // flat slow shuffle (queue) or unknown
        if (sp < c.rideEnterSpeed) return ActivityState.PAUSE to 0.65f
        return (if (ridingNow) ActivityState.RIDE else ActivityState.PAUSE) to 0.4f
    }

    /** GPS dropout (cloud, gondola, tunnel): rely on barometer + vibration, hold otherwise. */
    private fun rawNoGps(v: Float): Pair<ActivityState, Float> = when {
        v > c.ascendVz && vib < c.walkVib -> ActivityState.LIFT to 0.5f
        v < c.descendVz * 2 && vib > c.rideVib -> ActivityState.RIDE to 0.5f
        state == ActivityState.LIFT && v >= -0.2f && vib < c.walkVib -> ActivityState.LIFT to 0.35f // tunnel / flat part of lift
        state == ActivityState.RIDE && vib > c.rideVib * 0.8f -> ActivityState.RIDE to 0.35f
        else -> state to 0.25f
    }
}
