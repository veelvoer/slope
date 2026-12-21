package be.veelvoer.slope.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 1-D Kalman filter for ground speed (m/s). Measurements are weighted by the GPS' own reported accuracy:
 *  - Doppler speed (Location.speed) with its speedAccuracy when available - the best source
 *  - otherwise position-derived speed (distance between fixes / dt) with an error from the horizontal accuracy
 * Impossible jumps (more than ~12 m/s² or > 45 m/s) are rejected as GPS glitches. Near-zero readings snap to 0
 * so a standing board shows 0, not 2 km/h.
 */
class SpeedFilter(
    private val maxSpeed: Float = 45f,     // 162 km/h: beyond anything on a snowboard
    private val maxAccel: Float = 12f,     // m/s², ~1.2 g
    private val processNoise: Float = 3f,  // (m/s)² per second: how fast real speed may change
) {
    var speed = 0f; private set
    private var variance = 100f
    private var started = false
    private var rejected = 0
    /** Last measurement was accepted? (debug view) */
    var lastAccepted = true; private set

    fun reset() { speed = 0f; variance = 100f; started = false; rejected = 0 }

    /**
     * @param doppler Location.speed or null, @param speedAcc its accuracy (m/s) or null
     * @param positionSpeed speed from consecutive fixes or null, @param horizAcc horizontal accuracy in m or null
     * @param dt seconds since the previous update (>0)
     */
    fun update(doppler: Float?, speedAcc: Float?, positionSpeed: Float?, horizAcc: Float?, dt: Float): Float {
        val d = dt.coerceIn(0.05f, 10f)
        if (started) variance += processNoise * d
        val useDoppler = doppler != null && (speedAcc == null || speedAcc < 4f)
        val z: Float; val r: Float
        when {
            useDoppler -> { z = doppler!!; val a = (speedAcc ?: 1.0f).coerceIn(0.25f, 4f); r = a * a }
            positionSpeed != null -> { z = positionSpeed; val e = 1.4f * (horizAcc ?: 10f).coerceIn(3f, 50f) / d; r = max(4f, e * e) }
            else -> { lastAccepted = false; return speed } // nothing usable: coast
        }
        if (z < 0f || z > maxSpeed) return reject()
        if (!started) { started = true; speed = z; variance = r; lastAccepted = true; return speed }
        val sigma = sqrt(variance + r)
        val limit = maxAccel * d + 3f * sigma
        if (abs(z - speed) > limit) {
            // a few consecutive "outliers" mean the real speed changed (or we lost track): re-lock
            if (++rejected >= 3) { speed = z; variance = r; rejected = 0; lastAccepted = true; return speed }
            return reject()
        }
        rejected = 0
        val k = variance / (variance + r)
        speed += k * (z - speed); variance *= (1 - k)
        if (speed < 0.35f && z < 0.35f) speed = 0f   // standing still
        speed = min(max(speed, 0f), maxSpeed)
        lastAccepted = true
        return speed
    }

    private fun reject(): Float { lastAccepted = false; return speed }
}
