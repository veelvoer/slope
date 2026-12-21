package be.veelvoer.slope.service

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.*
import android.location.Location
import android.os.BatteryManager
import android.os.Looper
import be.veelvoer.slope.domain.SensorSample
import be.veelvoer.slope.domain.SpeedFilter
import android.os.Build
import be.veelvoer.slope.BuildConfig
import android.os.SystemClock
import com.google.android.gms.location.*
import kotlin.math.sqrt

/**
 * Collects accelerometer / gyro / barometer / GPS and turns them into one fused sample per second.
 * - vibration: RMS of |a| - g (gravity removed) over the last second
 * - air: milliseconds with |a| < 0.35 g (free fall) -> jumps (>= 150 ms)
 * - turns: zero-crossings of smoothed gyro rate (rad/s) around the vertical-ish axis with hysteresis
 * - altitude: barometric (calibrated against GPS altitude with a slow complementary filter)
 */
class SensorHub(private val ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val fused = LocationServices.getFusedLocationProviderClient(ctx)
    private val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    @Volatile var location: Location? = null; private set
    private var pressure = Float.NaN
    private var baroOffset = 0.0 // GPS alt - baro alt, slow filter
    private var baroOffsetInit = false
    // accel accumulators for the current second
    private var accSq = 0.0; private var accN = 0
    private var peakG = 1f
    private var freeFallMs = 0; private var lastAccT = 0L; private var curFall = 0; private var jumps = 0
    private var turns = 0; private var gyroSm = 0f; private var gyroSign = 0
    private var hr = 0
    private var interval = 1000L
    val hasBaro get() = sm.getDefaultSensor(Sensor.TYPE_PRESSURE) != null

    private val speedFilter = SpeedFilter()
    private var lastFixNs = 0L
    private var prev: Location? = null
    @Volatile private var rawSpeed = 0f
    @Volatile private var accuracy = -1f
    @Volatile var lastFixAccepted = true; private set

    private val recent = ArrayDeque<Location>()
    private var gpsAltSm = Double.NaN

    private fun process(loc: Location) {
        val t = loc.elapsedRealtimeNanos
        if (t <= lastFixNs) return                      // duplicate / out-of-order fix
        val dt = if (lastFixNs == 0L) 1f else ((t - lastFixNs) / 1e9f)
        lastFixNs = t
        val horiz = if (loc.hasAccuracy()) loc.accuracy else null
        accuracy = horiz ?: -1f
        if (horiz != null && horiz > 40f) { lastFixAccepted = false; return } // useless fix (cloud, canyon, indoors)
        var doppler = if (loc.hasSpeed()) loc.speed else null
        val speedAcc = if (Build.VERSION.SDK_INT >= 26 && loc.hasSpeedAccuracy()) loc.speedAccuracyMetersPerSecond else null
        val pv = prev
        var posSpeed = if (pv != null && dt in 0.3f..6f) pv.distanceTo(loc) / dt else null
        prev = loc
        // Cross-check Doppler against displacement over the last ~3 s; a Doppler that contradicts a
        // consistent track (bad chipset / replayed fixes) is dropped in favour of the track.
        recent.addLast(loc)
        while (recent.size > 2 && (loc.elapsedRealtimeNanos - recent.first().elapsedRealtimeNanos) > 4_000_000_000L) recent.removeFirst()
        val span = (loc.elapsedRealtimeNanos - recent.first().elapsedRealtimeNanos) / 1e9f
        val win = if (span >= 1.8f) recent.first().distanceTo(loc) / span else -1f
        if (win >= 0f && doppler != null) {
            val slack = maxOf(3f, 0.4f * win, 2.5f * (horiz ?: 5f) / span)
            if (kotlin.math.abs(doppler - win) > slack) { doppler = null; posSpeed = win }
        }
        rawSpeed = doppler ?: posSpeed ?: 0f
        val filtered = speedFilter.update(doppler, speedAcc, posSpeed, horiz, dt)
        if (BuildConfig.DEBUG) android.util.Log.d("SlopeSpeed", "dt=%.2f span=%.1f win=%.1f dop=%s acc=%s pos=%s hAcc=%s -> %.2f accepted=%s".format(dt, span, win, doppler, speedAcc, posSpeed, horiz, filtered, speedFilter.lastAccepted))
        lastFixAccepted = speedFilter.lastAccepted
        location = loc
        if (loc.hasAltitude()) { // no barometer: smooth the noisy GPS altitude (±10 m per fix) instead of using it raw
            val vAcc = if (Build.VERSION.SDK_INT >= 26 && loc.hasVerticalAccuracy()) loc.verticalAccuracyMeters.coerceIn(2f, 30f) else 8f
            val a = (4f / vAcc).coerceIn(0.05f, 0.3f)
            gpsAltSm = if (gpsAltSm.isNaN()) loc.altitude else gpsAltSm + a * (loc.altitude - gpsAltSm)
        }
        if (loc.hasAltitude() && !pressure.isNaN()) {
            val b = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressure).toDouble()
            val off = loc.altitude - b
            baroOffset = if (!baroOffsetInit) off else baroOffset + 0.02 * (off - baroOffset)
            baroOffsetInit = true
        }
    }

    private val cb = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) { r.locations.forEach(::process) }
    }

    @SuppressLint("MissingPermission")
    fun start(intervalMs: Long = 1000L) {
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        requestLocation(intervalMs)
    }

    /** Adaptive GPS interval: fast while riding, slower while resting / low power. */
    @SuppressLint("MissingPermission")
    fun requestLocation(intervalMs: Long) {
        interval = intervalMs
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2).setWaitForAccurateLocation(false).build()
        fused.requestLocationUpdates(req, cb, Looper.getMainLooper())
    }
    val currentInterval get() = interval

    fun stop() { sm.unregisterListener(this); fused.removeLocationUpdates(cb) }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val m = sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble())
                val dev = m - SensorManager.GRAVITY_EARTH
                accSq += dev * dev; accN++
                val g = (m / SensorManager.GRAVITY_EARTH).toFloat()
                if (g > peakG) peakG = g
                val t = e.timestamp / 1_000_000
                val dt = if (lastAccT == 0L) 0 else (t - lastAccT).toInt().coerceIn(0, 100)
                lastAccT = t
                if (g < 0.35f) { curFall += dt } else { if (curFall >= 150) { jumps++; } ; if (curFall >= 150) freeFallMs += curFall; curFall = 0 }
            }
            Sensor.TYPE_GYROSCOPE -> {
                val w = e.values[2]
                gyroSm += 0.15f * (w - gyroSm)
                val sign = if (gyroSm > 0.6f) 1 else if (gyroSm < -0.6f) -1 else 0
                if (sign != 0 && sign != gyroSign) { if (gyroSign != 0) turns++; gyroSign = sign }
            }
            Sensor.TYPE_PRESSURE -> pressure = if (pressure.isNaN()) e.values[0] else pressure + 0.12f * (e.values[0] - pressure) // ~0.1 m noise instead of ~0.5 m
        }
    }

    fun setHeartRate(bpm: Int) { hr = bpm }
    fun batteryPct(): Int = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    /** Called once per second. */
    fun snapshot(nowMs: Long): Pair<SensorSample, Extras> {
        val loc = location
        val ageMs = (SystemClock.elapsedRealtimeNanos() - lastFixNs) / 1_000_000L
        val fresh = loc != null && lastFixNs != 0L && ageMs < maxOf(4000L, interval * 5 / 2)
        val vib = if (accN > 0) sqrt(accSq / accN).toFloat() else 0f
        val baroAlt = if (!pressure.isNaN() && baroOffsetInit)
            SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressure) + baroOffset else null
        val alt = baroAlt ?: if (fresh && !gpsAltSm.isNaN()) gpsAltSm else null
        val speed = if (fresh) speedFilter.speed else null
        val x = Extras(peakG, freeFallMs, jumps, turns, batteryPct(), hr, rawSpeed, accuracy)
        accSq = 0.0; accN = 0; peakG = 1f; freeFallMs = 0; jumps = 0; turns = 0
        return SensorSample(nowMs, speed, alt, vib, loc?.latitude ?: 0.0, loc?.longitude ?: 0.0) to x
    }
}
