package be.veelvoer.slope.domain.stats

import be.veelvoer.slope.domain.*
import kotlin.math.*

object Geo {
    fun distM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }
}

object StatsCalc {
    private const val MAX_STEP_M = 300.0 // ignore teleports (GPS glitch)
    const val MIN_MOVING_MPS = 0.7f

    /** (gain, loss) in metres with a 1.5 m deadband so altitude noise is not counted as climbing/descending. */
    fun vertical(alts: List<Double>, deadband: Double = 1.5): Pair<Double, Double> {
        if (alts.isEmpty()) return 0.0 to 0.0
        var ref = alts[0]; var gain = 0.0; var loss = 0.0; var sm = alts[0]
        for (raw in alts) { sm += 0.25 * (raw - sm); val a = sm; if (a > ref + deadband) { gain += a - ref; ref = a } else if (a < ref - deadband) { loss += ref - a; ref = a } }
        val end = alts.last() // flush the part still inside the deadband / smoothing lag
        if (end > ref) gain += end - ref else loss += ref - end
        return gain to loss
    }

    fun run(pts: List<TrackPoint>, seg: Segment): RunStats {
        val s = pts.subList(seg.startIdx, seg.endIdx + 1)
        var dist = 0.0; var top = 0f; var topIdx = seg.startIdx
        var maxSlope = 0f; var slopeSum = 0.0; var slopeN = 0
        var maxG = 0f; var air = 0L; var jumps = 0; var turns = 0
        val drop = vertical(s.map { it.altM }).second
        for (i in s.indices) {
            val p = s[i]
            if (p.speedMps > top) { top = p.speedMps; topIdx = seg.startIdx + i }
            maxG = max(maxG, p.gForce); air += p.airMs; jumps += p.jumps; turns += p.turns
            if (i > 0) {
                val q = s[i - 1]
                val d = Geo.distM(q.lat, q.lon, p.lat, p.lon)
                if (d < MAX_STEP_M && p.speedMps >= MIN_MOVING_MPS) { // GPS jitter while standing is not distance
                    dist += d
                    val dz = q.altM - p.altM
                    if (d > 3.0) {
                        val a = Math.toDegrees(atan2(dz, d)).toFloat()
                        maxSlope = max(maxSlope, a); slopeSum += max(a, 0f); slopeN++
                    }
                }
            }
        }
        val dur = s.last().timeMs - s.first().timeMs
        val avg = if (dur > 0) (dist / (dur / 1000.0)).toFloat() else 0f
        return RunStats(top, topIdx, avg, dist, drop, dur, maxSlope.coerceAtMost(75f),
            if (slopeN > 0) (slopeSum / slopeN).toFloat() else 0f, maxG, air, jumps, turns,
            s.first().altM, s.last().altM)
    }
}

data class DayTotals(
    val descentM: Double, val ascentM: Double, val distanceM: Double,
    val rideMs: Long, val liftMs: Long, val pauseMs: Long,
    val runs: Int, val lifts: Int, val topSpeedMps: Float, val avgRideSpeedMps: Float,
    val maxAltM: Double, val minAltM: Double, val activeRatio: Float,
    val calories: Int, val maxG: Float, val airtimeMs: Long, val jumps: Int,
)

object DayCalc {
    fun totals(pts: List<TrackPoint>, segs: List<Segment>, weightKg: Float = 75f): DayTotals {
        var desc = 0.0; var asc = 0.0; var dist = 0.0
        var ride = 0L; var lift = 0L; var pause = 0L; var runs = 0; var lifts = 0
        var top = 0f; var rideDist = 0.0; var maxG = 0f; var air = 0L; var jumps = 0
        for (sg in segs) {
            val d = pts[sg.endIdx].timeMs - pts[sg.startIdx].timeMs + 1000
            when (sg.state) {
                ActivityState.RIDE -> { ride += d; runs++ }
                ActivityState.LIFT -> { lift += d; lifts++ }
                ActivityState.PAUSE -> pause += d
            }
            for (i in sg.startIdx + 1..sg.endIdx) {
                val a = pts[i - 1]; val b = pts[i]
                val dd = Geo.distM(a.lat, a.lon, b.lat, b.lon)
                if (dd >= 300.0 || b.speedMps < StatsCalc.MIN_MOVING_MPS) continue
                dist += dd
                if (sg.state == ActivityState.RIDE) rideDist += dd
            }
            val (g, l) = StatsCalc.vertical((sg.startIdx..sg.endIdx).map { pts[it].altM })
            if (sg.state == ActivityState.RIDE) desc += l
            if (sg.state == ActivityState.LIFT) asc += g
            if (sg.state == ActivityState.RIDE) for (i in sg.startIdx..sg.endIdx) {
                top = max(top, pts[i].speedMps); maxG = max(maxG, pts[i].gForce)
                air += pts[i].airMs; jumps += pts[i].jumps
            }
        }
        val total = (ride + lift + pause).coerceAtLeast(1)
        val kcal = (ride / 3.6e6 * 5.3 * weightKg + pause / 3.6e6 * 1.5 * weightKg + lift / 3.6e6 * 1.8 * weightKg).roundToInt()
        return DayTotals(desc, asc, dist, ride, lift, pause, runs, lifts, top,
            if (ride > 0) (rideDist / (ride / 1000.0)).toFloat() else 0f,
            pts.maxOfOrNull { it.altM } ?: 0.0, pts.minOfOrNull { it.altM } ?: 0.0,
            (ride + lift).toFloat() / total, kcal, maxG, air, jumps)
    }
}

/** Badges on runs: fastest / longest / steepest / biggest drop. */
enum class RunBadge { FASTEST, LONGEST, STEEPEST, BIGGEST_DROP }

object Ranking {
    fun badges(runs: List<RunStats>): Map<Int, Set<RunBadge>> {
        if (runs.size < 2) return emptyMap()
        val m = HashMap<Int, MutableSet<RunBadge>>()
        fun add(i: Int, b: RunBadge) { m.getOrPut(i) { mutableSetOf() }.add(b) }
        add(runs.indices.maxBy { runs[it].topSpeedMps }, RunBadge.FASTEST)
        add(runs.indices.maxBy { runs[it].distanceM }, RunBadge.LONGEST)
        add(runs.indices.maxBy { runs[it].maxSlopeDeg }, RunBadge.STEEPEST)
        add(runs.indices.maxBy { runs[it].verticalDropM }, RunBadge.BIGGEST_DROP)
        return m
    }
}
