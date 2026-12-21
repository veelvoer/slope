package be.veelvoer.slope

import be.veelvoer.slope.domain.*
import be.veelvoer.slope.domain.stats.*
import org.junit.Assert.*
import org.junit.Test

class StatsTest {
    private fun pts(n: Int, speed: Float = 10f, dAlt: Double = -2.0, air: Int = 0) = (0 until n).map {
        TrackPoint(it * 1000L, 46.0 - it * 10.0 / 111_000.0, 7.0, 2000.0 + it * dAlt, speed, 1f, 1.2f, ActivityState.RIDE, 1f, airMs = air)
    }

    @Test fun runStats() {
        val p = pts(61)
        val r = StatsCalc.run(p, Segment(ActivityState.RIDE, 0, 60))
        assertEquals(600.0, r.distanceM, 10.0)
        assertEquals(120.0, r.verticalDropM, 0.01)
        assertEquals(60_000L, r.durationMs)
        assertEquals(11.3f, r.maxSlopeDeg, 0.5f)
        assertEquals(10f, r.avgSpeedMps, 0.5f)
    }

    @Test fun dayTotals() {
        val p = pts(61)
        val t = DayCalc.totals(p, listOf(Segment(ActivityState.RIDE, 0, 60)))
        assertEquals(1, t.runs); assertEquals(120.0, t.descentM, 0.01)
    }

    @Test fun badges() {
        val a = RunStats(10f, 0, 5f, 500.0, 100.0, 1000, 20f, 10f, 1f, 0, 0, 0, 2000.0, 1900.0)
        val b = a.copy(topSpeedMps = 20f, distanceM = 200.0)
        val m = Ranking.badges(listOf(a, b))
        assertTrue(RunBadge.FASTEST in m[1]!!); assertTrue(RunBadge.LONGEST in m[0]!!)
    }

    @Test fun standingJitterAddsNoDistance() {
        val p = (0 until 120).map {
            val j = if (it % 2 == 0) 0.00003 else -0.00003 // ~3 m of GPS wobble
            TrackPoint(it * 1000L, 46.0 + j, 7.0 - j, 2000.0, 0.1f, 0.2f, 1f, ActivityState.PAUSE, 1f)
        }
        val t = DayCalc.totals(p, listOf(Segment(ActivityState.PAUSE, 0, 119)))
        assertEquals(0.0, t.distanceM, 0.5)
    }

    @Test fun altitudeNoiseIsNotDescent() {
        val rnd = java.util.Random(1)
        val flat = List(600) { 1500.0 + rnd.nextGaussian() * 0.4 }
        assertEquals(0.0, StatsCalc.vertical(flat).second, 1.5)
        val real = List(300) { 2000.0 - it * 0.5 + rnd.nextGaussian() * 0.4 } // 150 m real drop
        assertEquals(150.0, StatsCalc.vertical(real).second, 5.0)
    }
}
