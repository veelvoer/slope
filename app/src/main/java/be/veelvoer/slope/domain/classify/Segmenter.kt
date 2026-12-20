package be.veelvoer.slope.domain.classify

import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.Segment
import be.veelvoer.slope.domain.TrackPoint

/** Builds segments from per-point states and cleans them up. */
object Segmenter {
    const val MIN_RIDE_MS = 15_000L
    const val MIN_LIFT_MS = 40_000L
    /** A stop shorter than this between two rides belongs to the same run. */
    const val MAX_INRUN_STOP_MS = 45_000L

    fun build(pts: List<TrackPoint>, manual: List<Segment> = emptyList()): List<Segment> {
        if (pts.isEmpty()) return emptyList()
        var segs = raw(backdate(pts.map { it.state }))
        segs = absorb(pts, segs)
        // manual overrides win (applied last)
        return applyManual(pts, segs, manual)
    }

    /** A state is only confirmed after a dwell time; move each confirmed transition back to where it really began. */
    fun backdate(states: List<ActivityState>): List<ActivityState> {
        val out = states.toMutableList()
        for (i in 1 until states.size) if (states[i] != states[i - 1]) {
            val lag = when (states[i]) { ActivityState.LIFT -> 15; ActivityState.RIDE -> 6; ActivityState.PAUSE -> 8 }
            for (k in i - lag + 1 until i) if (k >= 0 && states[k] == states[i - 1]) out[k] = states[i] else if (k >= 0) break
        }
        return out
    }

    private fun raw(states: List<ActivityState>): List<Segment> {
        val out = ArrayList<Segment>()
        var s = 0
        for (i in 1..states.size) {
            if (i == states.size || states[i] != states[s]) {
                out += Segment(states[s], s, i - 1); s = i
            }
        }
        return out
    }

    private fun dur(p: List<TrackPoint>, s: Segment) =
        p[s.endIdx].timeMs - p[s.startIdx].timeMs + 1000

    private fun absorb(p: List<TrackPoint>, input: List<Segment>): List<Segment> {
        var segs = input
        var changed = true
        while (changed) {
            changed = false
            val next = ArrayList<Segment>()
            for ((k, s) in segs.withIndex()) {
                val prev = segs.getOrNull(k - 1); val nxt = segs.getOrNull(k + 1)
                val d = dur(p, s)
                val relabel: ActivityState? = when {
                    // short stop in the middle of a run -> same run
                    s.state == ActivityState.PAUSE && prev?.state == ActivityState.RIDE &&
                        nxt?.state == ActivityState.RIDE && d < MAX_INRUN_STOP_MS -> ActivityState.RIDE
                    // blips
                    s.state == ActivityState.RIDE && d < MIN_RIDE_MS && prev != null && nxt != null -> prev.state
                    s.state == ActivityState.LIFT && d < MIN_LIFT_MS && prev != null && nxt != null ->
                        if (prev.state == nxt.state) prev.state else ActivityState.PAUSE
                    else -> null
                }
                if (relabel != null && relabel != s.state) { next += s.copy(state = relabel); changed = true }
                else next += s
            }
            segs = merge(next)
        }
        return segs
    }

    private fun merge(l: List<Segment>): List<Segment> {
        val out = ArrayList<Segment>()
        for (s in l) {
            val last = out.lastOrNull()
            if (last != null && last.state == s.state && last.manual == s.manual)
                out[out.size - 1] = last.copy(endIdx = s.endIdx) else out += s
        }
        return out
    }

    /** Manual segments are expressed in point time range and override the auto labels. */
    private fun applyManual(p: List<TrackPoint>, auto: List<Segment>, manual: List<Segment>): List<Segment> {
        if (manual.isEmpty()) return auto
        val states = MutableList(p.size) { ActivityState.PAUSE }
        auto.forEach { s -> for (i in s.startIdx..s.endIdx) states[i] = s.state }
        manual.forEach { s -> for (i in s.startIdx..s.endIdx.coerceAtMost(p.lastIndex)) states[i] = s.state }
        return merge(raw(states))
    }
}
