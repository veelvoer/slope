package be.veelvoer.slope

import be.veelvoer.slope.domain.SpeedFilter
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class SpeedFilterTest {
    private val rnd = Random(7)
    private fun noise(s: Float) = (rnd.nextFloat() - 0.5f) * 2f * s

    @Test fun constantSpeedWithNoiseIsAccurate() {
        val f = SpeedFilter(); var err = 0f; var n = 0
        repeat(120) { i ->
            val out = f.update(10f + noise(1.2f), 1.0f, null, 5f, 1f)
            if (i > 10) { err += abs(out - 10f); n++ }
        }
        assertTrue("mean error ${err / n}", err / n < 0.6f)
    }

    @Test fun singleGlitchSpikeIsRejected() {
        val f = SpeedFilter(); repeat(20) { f.update(10f, 0.5f, null, 5f, 1f) }
        val out = f.update(38f, 0.5f, null, 5f, 1f)   // jumps 28 m/s in 1 s
        assertEquals(10f, out, 1.5f)
        assertEquals(10f, f.update(10f, 0.5f, null, 5f, 1f), 1.0f)
    }

    @Test fun impossibleSpeedNeverAccepted() {
        val f = SpeedFilter(); repeat(10) { f.update(12f, 0.5f, null, 5f, 1f) }
        repeat(5) { assertTrue(f.update(80f, 0.5f, null, 5f, 1f) <= 45f) }
    }

    @Test fun tracksRealAccelerationQuickly() {
        val f = SpeedFilter(); repeat(15) { f.update(0f, 0.3f, null, 5f, 1f) }
        var v = 0f; var out = 0f
        repeat(5) { v += 3f; out = f.update(v, 0.4f, null, 5f, 1f) }   // 3 m/s² for 5 s -> 15 m/s
        assertEquals(15f, out, 2.5f) // an EMA(0.35) would still be ~9 m/s here
    }

    @Test fun standingStillShowsZero() {
        val f = SpeedFilter(); repeat(30) { f.update(0.12f + noise(0.1f).coerceAtLeast(0f), 0.5f, null, 8f, 1f) }
        assertEquals(0f, f.speed, 0.001f)
    }

    @Test fun fallsBackToPositionSpeedWithoutDoppler() {
        val f = SpeedFilter(); var out = 0f
        repeat(30) { out = f.update(null, null, 8f + noise(1f), 6f, 1f) }
        assertEquals(8f, out, 1.2f)
    }

    @Test fun lowQualityDopplerIsDownWeighted() {
        val f = SpeedFilter(); repeat(20) { f.update(10f, 0.3f, null, 4f, 1f) }
        val out = f.update(13f, 3.5f, null, 4f, 1f) // poor accuracy claims +3 m/s
        assertTrue("moved too much: $out", out < 10.8f)
    }
}
