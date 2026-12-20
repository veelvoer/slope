package be.veelvoer.slope.domain

enum class ActivityState { LIFT, PAUSE, RIDE }

/** One fused sensor sample, ~1 Hz. speed/alt null means "no fix / no sensor" (GPS dropout). */
data class SensorSample(
    val timeMs: Long,
    val speedMps: Float?,
    val altitudeM: Double?,
    /** RMS of gravity-removed accelerometer magnitude over the last second (m/s²). */
    val vibration: Float,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

data class Classification(val state: ActivityState, val confidence: Float, val raw: ActivityState)

/** A recorded, classified point. */
data class TrackPoint(
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val altM: Double,
    val speedMps: Float,
    val vibration: Float,
    val gForce: Float,
    val state: ActivityState,
    val confidence: Float,
    val gpsValid: Boolean = true,
    /** Free-fall milliseconds within this second (accelerometer). */
    val airMs: Int = 0,
    val jumps: Int = 0,
    val turns: Int = 0,
    val batteryPct: Int = -1,
    val heartRate: Int = 0,
)

data class Segment(
    val state: ActivityState,
    val startIdx: Int,
    val endIdx: Int, // inclusive
    val manual: Boolean = false,
)

data class RunStats(
    val topSpeedMps: Float,
    val topSpeedIdx: Int,
    val avgSpeedMps: Float,
    val distanceM: Double,
    val verticalDropM: Double,
    val durationMs: Long,
    val maxSlopeDeg: Float,
    val avgSlopeDeg: Float,
    val maxG: Float,
    val airtimeMs: Long,
    val jumps: Int,
    val turns: Int,
    val startAltM: Double,
    val endAltM: Double,
)
