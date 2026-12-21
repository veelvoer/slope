package be.veelvoer.slope.domain.classify

import be.veelvoer.slope.domain.SensorSample
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** One piece of a synthetic day. Used by unit tests and by Demo mode. */
data class Phase(val kind: String, val seconds: Int, val speed: Float, val vz: Float, val vib: Float,
                 val gps: Boolean = true, val bearingDeg: Double = 180.0)

/** Generates a realistic day as 1 Hz samples. Deterministic for a given seed. */
object SyntheticTracks {
    fun generate(phases: List<Phase>, seed: Int = 1, startAlt: Double = 2200.0,
                 lat0: Double = 46.0, lon0: Double = 7.0, t0: Long = 1_700_000_000_000L,
                 altNoise: Float = 0f): Pair<List<SensorSample>, List<String>> {
        val rnd = Random(seed)
        val out = ArrayList<SensorSample>(); val labels = ArrayList<String>()
        var t = t0; var alt = startAlt; var lat = lat0; var lon = lon0
        for ((pi, ph) in phases.withIndex()) repeat(ph.seconds) { i ->
            val sp = (ph.speed + rnd.nextFloat() * 0.6f - 0.3f + if (ph.kind == "RIDE") 1.5f * sin(i / 4.0).toFloat() else 0f).coerceAtLeast(0f)
            alt += ph.vz + (rnd.nextFloat() - 0.5f) * 0.3f
            // winding route: switchbacks on rides, gentle curves on lifts, so every lap draws its own line
            val wob = when (ph.kind) { "RIDE" -> 48.0 * sin(i / 9.0 + pi) ; "LIFT" -> 14.0 * sin(i / 30.0 + pi * 1.7) ; else -> 0.0 }
            val b = Math.toRadians(ph.bearingDeg + wob)
            lat += cos(b) * sp / 111_000.0; lon += sin(b) * sp / (111_000.0 * cos(Math.toRadians(lat0)))
            val vib = (ph.vib + (rnd.nextFloat() - 0.5f) * ph.vib * 0.4f).coerceAtLeast(0f)
            out += SensorSample(t, if (ph.gps) sp else null, alt + (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f) * 2f * altNoise, vib, lat, lon)
            labels += ph.kind
            t += 1000
        }
        return out to labels
    }

    fun lift(s: Int, gps: Boolean = true) = Phase("LIFT", s, 4.5f, 1.8f, 0.3f, gps, 0.0)
    fun ride(s: Int) = Phase("RIDE", s, 9f, -2.2f, 2.5f)
    fun pause(s: Int) = Phase("PAUSE", s, 0.1f, 0f, 0.15f)
    fun queue(s: Int) = Phase("PAUSE", s, 0.9f, 0f, 0.5f)
    fun traverse(s: Int) = Phase("RIDE", s, 3.5f, -0.1f, 1.8f)
    fun walkUp(s: Int) = Phase("PAUSE", s, 1.2f, 0.4f, 3.2f)
    fun liftDown(s: Int) = Phase("PAUSE", s, 4.5f, -1.8f, 0.3f)

    fun flatLift(s: Int) = Phase("LIFT", s, 4.0f, 0.1f, 0.3f, true, 0.0)
    fun liftStop(s: Int) = Phase("LIFT", s, 0.1f, 0f, 0.3f, true, 0.0)   // chair stopped mid-line
    fun slowRide(s: Int) = Phase("RIDE", s, 4.0f, -0.7f, 1.8f)           // beginner / green run

    /** A harder day: stopped chairs, flat lift parts, slow greens, noisy GPS-only altitude. */
    fun harshDay(): Pair<List<SensorSample>, List<String>> {
        val ph = ArrayList<Phase>()
        ph += pause(90)
        repeat(6) { n ->
            ph += queue(50); ph += lift(150 + n * 10); ph += liftStop(35); ph += lift(120); ph += flatLift(40)
            ph += pause(25); ph += ride(70); ph += slowRide(50); ph += ride(60)
            if (n == 3) ph += pause(600)
        }
        return generate(ph, altNoise = 2.5f)
    }

    fun demoDay(): Pair<List<SensorSample>, List<String>> {
        val ph = ArrayList<Phase>()
        ph += pause(120)
        repeat(9) { n ->
            ph += queue(60 + n * 10); ph += lift(300 + n * 15, gps = n % 4 != 2)
            ph += pause(30); ph += ride(110 + n * 8)
            if (n % 3 == 1) { ph += pause(25); ph += ride(60) }
            if (n % 4 == 2) { ph += traverse(40); ph += ride(50) }
            if (n == 4) ph += pause(900) // lunch
        }
        return generate(ph)
    }
}
