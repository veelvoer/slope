package be.veelvoer.slope.domain.stats

import be.veelvoer.slope.data.SessionEntity

data class Achievement(val id: String, val title: Int, val unlocked: Boolean, val progress: Float)

data class Lifetime(
    val days: Int, val runs: Int, val descentM: Double, val distanceM: Double, val rideMs: Long,
    val topSpeedMps: Float, val topSession: SessionEntity?, val bestDay: SessionEntity?, val longestRunM: Double,
    val longestStreak: Int, val currentStreak: Int, val resorts: List<Pair<String, Double>>, val maxAltM: Double,
    val jumps: Int, val airMs: Long, val achievements: List<Achievement>,
)

object LifetimeCalc {
    fun compute(all: List<SessionEntity>): Lifetime {
        val s = all.filter { !it.active && it.runs > 0 }
        val descent = s.sumOf { it.descentM }; val dist = s.sumOf { it.distanceM }
        val top = s.maxByOrNull { it.topSpeedMps }
        val dayKeys = s.map { it.startMs / 86_400_000L }.toSortedSet().toList()
        var best = 0; var run = 0; var prev = Long.MIN_VALUE
        for (d in dayKeys) { run = if (d == prev + 1) run + 1 else 1; best = maxOf(best, run); prev = d }
        val today = System.currentTimeMillis() / 86_400_000L
        var cur = 0; var d = if (dayKeys.lastOrNull() == today || dayKeys.lastOrNull() == today - 1) dayKeys.last() else Long.MIN_VALUE
        while (d != Long.MIN_VALUE && d in dayKeys) { cur++; d-- }
        val resorts = s.groupBy { it.resort.ifBlank { "—" } }.map { it.key to it.value.sumOf { x -> x.descentM } }.sortedByDescending { it.second }
        val topKmh = (top?.topSpeedMps ?: 0f) * 3.6f
        fun a(id: String, t: Int, v: Double, goal: Double) = Achievement(id, t, v >= goal, (v / goal).coerceIn(0.0, 1.0).toFloat())
        val ach = listOf(
            a("km100", be.veelvoer.slope.R.string.ach_100km, dist, 100_000.0),
            a("km1000", be.veelvoer.slope.R.string.ach_1000km, dist, 1_000_000.0),
            a("everest", be.veelvoer.slope.R.string.ach_everest, descent, 8848.0),
            a("v50k", be.veelvoer.slope.R.string.ach_50k_vert, descent, 50_000.0),
            a("kmh50", be.veelvoer.slope.R.string.ach_50, topKmh.toDouble(), 50.0),
            a("kmh70", be.veelvoer.slope.R.string.ach_70, topKmh.toDouble(), 70.0),
            a("kmh100", be.veelvoer.slope.R.string.ach_100, topKmh.toDouble(), 100.0),
            a("days10", be.veelvoer.slope.R.string.ach_10days, s.size.toDouble(), 10.0),
            a("runs100", be.veelvoer.slope.R.string.ach_100runs, s.sumOf { it.runs }.toDouble(), 100.0),
            a("streak3", be.veelvoer.slope.R.string.ach_streak3, best.toDouble(), 3.0),
            a("air", be.veelvoer.slope.R.string.ach_air, s.sumOf { it.airMs } / 1000.0, 60.0),
        )
        return Lifetime(s.size, s.sumOf { it.runs }, descent, dist, s.sumOf { it.rideMs }, top?.topSpeedMps ?: 0f, top,
            s.maxByOrNull { it.descentM }, s.maxOfOrNull { it.longestRunM } ?: 0.0, best, cur, resorts,
            s.maxOfOrNull { it.maxAltM } ?: 0.0, s.sumOf { it.jumps }, s.sumOf { it.airMs }, ach)
    }
}
