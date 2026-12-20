package be.veelvoer.slope.data

import android.content.Context
import androidx.room.Room
import be.veelvoer.slope.domain.*
import be.veelvoer.slope.domain.classify.Segmenter
import be.veelvoer.slope.domain.stats.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Module @InstallIn(SingletonComponent::class)
object DbModule {
    @Provides @Singleton fun db(@ApplicationContext c: Context): SlopeDb =
        Room.databaseBuilder(c, SlopeDb::class.java, "slope.db").build()
    @Provides fun dao(db: SlopeDb): SlopeDao = db.dao()
}

/** A fully analysed day. */
data class Day(
    val session: SessionEntity,
    val points: List<TrackPoint>,
    val segments: List<Segment>,
    val totals: DayTotals,
    val runs: List<Pair<Segment, RunStats>>,
    val badges: Map<Int, Set<RunBadge>>,
    val names: Map<Long, String>,
)

@Singleton
class Repo @Inject constructor(private val dao: SlopeDao, private val settings: SettingsRepo) {
    val sessions = dao.sessions()
    fun sessionFlow(id: Long) = dao.sessionFlow(id)
    suspend fun session(id: Long) = dao.session(id)
    suspend fun activeSession() = dao.activeSession()
    suspend fun createSession(start: Long, demo: Boolean) = dao.insertSession(SessionEntity(startMs = start, demo = demo))
    suspend fun addPoints(sid: Long, p: List<TrackPoint>) = dao.insertPoints(p.map { PointEntity.of(sid, it) })
    suspend fun lastPoints(sid: Long, n: Int) = dao.lastPoints(sid, n).map { it.toPoint() }.reversed()
    suspend fun deleteSession(id: Long) { dao.deletePoints(id); dao.deleteManual(id); dao.deleteSession(id) }
    suspend fun updateMeta(id: Long, name: String, resort: String, weather: String) {
        dao.session(id)?.let { dao.updateSession(it.copy(name = name, resort = resort, weather = weather)) }
    }
    suspend fun renameRun(sid: Long, startMs: Long, name: String) = dao.upsertName(RunNameEntity("$sid:$startMs", name))

    suspend fun relabel(sid: Long, startMs: Long, endMs: Long, state: ActivityState) {
        dao.insertManual(ManualSegEntity(0, sid, startMs, endMs, state.ordinal)); finalise(sid)
    }
    suspend fun clearManual(sid: Long) { dao.deleteManual(sid); finalise(sid) }

    suspend fun load(id: Long): Day? = withContext(Dispatchers.Default) {
        val s = dao.session(id) ?: return@withContext null
        val pts = dao.points(id).map { it.toPoint() }
        if (pts.isEmpty()) return@withContext null
        val idxOf = { t: Long -> pts.indexOfFirst { it.timeMs >= t }.let { if (it < 0) pts.lastIndex else it } }
        val manual = dao.manual(id).map { Segment(ActivityState.entries[it.state], idxOf(it.startMs), idxOf(it.endMs), true) }
        val segs = Segmenter.build(pts, manual)
        val runs = segs.filter { it.state == ActivityState.RIDE }.map { it to StatsCalc.run(pts, it) }
        val names = dao.names(id).associate { it.key.substringAfter(':').toLong() to it.name }
        val w = settings.flow.first().weightKg
        Day(s, pts, segs, DayCalc.totals(pts, segs, w), runs, Ranking.badges(runs.map { it.second }), names)
    }

    /** Recompute cached aggregates. Called on stop and after edits. */
    suspend fun finalise(id: Long, end: Long? = null, active: Boolean? = null) {
        val d = load(id)
        val s = dao.session(id) ?: return
        if (d == null) { dao.updateSession(s.copy(endMs = end ?: s.endMs, active = active ?: s.active)); return }
        val t = d.totals
        val top = d.points.maxBy { it.speedMps }
        dao.updateSession(s.copy(
            endMs = end ?: s.endMs, active = active ?: s.active,
            runs = t.runs, lifts = t.lifts, descentM = t.descentM, ascentM = t.ascentM, distanceM = t.distanceM,
            rideMs = t.rideMs, liftMs = t.liftMs, pauseMs = t.pauseMs, topSpeedMps = t.topSpeedMps,
            topLat = top.lat, topLon = top.lon, maxAltM = t.maxAltM,
            longestRunM = d.runs.maxOfOrNull { it.second.distanceM } ?: 0.0,
            biggestDropM = d.runs.maxOfOrNull { it.second.verticalDropM } ?: 0.0,
            maxG = t.maxG, airMs = t.airtimeMs, jumps = t.jumps, calories = t.calories,
            avgLat = d.points.map { it.lat }.average(), avgLon = d.points.map { it.lon }.average()))
    }

    suspend fun allPointsOf(id: Long) = dao.points(id).map { it.toPoint() }
    suspend fun manualOf(id: Long) = dao.manual(id)
    suspend fun allSessions() = dao.allSessions()
    suspend fun insertSessionRaw(s: SessionEntity) = dao.insertSession(s)
    suspend fun insertManualRaw(m: ManualSegEntity) = dao.insertManual(m)
}
