package be.veelvoer.slope.service

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.*
import android.location.Location
import android.os.BatteryManager
import android.os.Looper
import be.veelvoer.slope.domain.SensorSample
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
    @Volatile private var lastFixMs = 0L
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

    private val cb = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            r.lastLocation?.let { loc ->
                location = loc; lastFixMs = System.currentTimeMillis()
                if (loc.hasAltitude() && !pressure.isNaN()) {
                    val b = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressure).toDouble()
                    val off = loc.altitude - b
                    baroOffset = if (!baroOffsetInit) off else baroOffset + 0.02 * (off - baroOffset)
                    baroOffsetInit = true
                }
            }
        }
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
            Sensor.TYPE_PRESSURE -> pressure = e.values[0]
        }
    }

    fun setHeartRate(bpm: Int) { hr = bpm }
    fun batteryPct(): Int = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

    /** Called once per second. */
    fun snapshot(nowMs: Long): Pair<SensorSample, Extras> {
        val loc = location
        val fresh = loc != null && nowMs - lastFixMs < 4000
        val vib = if (accN > 0) sqrt(accSq / accN).toFloat() else 0f
        val baroAlt = if (!pressure.isNaN() && baroOffsetInit)
            SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, pressure) + baroOffset else null
        val alt = baroAlt ?: if (fresh && loc!!.hasAltitude()) loc.altitude else null
        val speed = if (fresh) (if (loc!!.hasSpeed()) loc.speed else 0f) else null
        val x = Extras(peakG, freeFallMs, jumps, turns, batteryPct(), hr)
        accSq = 0.0; accN = 0; peakG = 1f; freeFallMs = 0; jumps = 0; turns = 0
        return SensorSample(nowMs, speed, alt, vib, loc?.latitude ?: 0.0, loc?.longitude ?: 0.0) to x
    }
}
