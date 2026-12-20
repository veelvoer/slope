package be.veelvoer.slope.data

import androidx.room.*
import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.TrackPoint
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long = 0,
    val name: String = "",
    val resort: String = "",
    val weather: String = "",
    val demo: Boolean = false,
    val active: Boolean = true,
    // cached aggregates (filled when the session is finalised / edited)
    val runs: Int = 0, val lifts: Int = 0,
    val descentM: Double = 0.0, val ascentM: Double = 0.0, val distanceM: Double = 0.0,
    val rideMs: Long = 0, val liftMs: Long = 0, val pauseMs: Long = 0,
    val topSpeedMps: Float = 0f, val topLat: Double = 0.0, val topLon: Double = 0.0,
    val maxAltM: Double = 0.0, val longestRunM: Double = 0.0, val biggestDropM: Double = 0.0,
    val maxG: Float = 0f, val airMs: Long = 0, val jumps: Int = 0, val calories: Int = 0,
    val avgLat: Double = 0.0, val avgLon: Double = 0.0,
)

@Entity(tableName = "points", indices = [Index("sessionId", "timeMs")])
data class PointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timeMs: Long, val lat: Double, val lon: Double, val altM: Double,
    val speed: Float, val vib: Float, val g: Float, val state: Int, val conf: Float,
    val gps: Boolean, val airMs: Int, val jumps: Int, val turns: Int, val battery: Int, val hr: Int,
) {
    fun toPoint() = TrackPoint(timeMs, lat, lon, altM, speed, vib, g, ActivityState.entries[state], conf, gps, airMs, jumps, turns, battery, hr)
    companion object {
        fun of(sid: Long, p: TrackPoint) = PointEntity(0, sid, p.timeMs, p.lat, p.lon, p.altM, p.speedMps, p.vibration,
            p.gForce, p.state.ordinal, p.confidence, p.gpsValid, p.airMs, p.jumps, p.turns, p.batteryPct, p.heartRate)
    }
}

@Entity(tableName = "manual_segments", indices = [Index("sessionId")])
data class ManualSegEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long, val startMs: Long, val endMs: Long, val state: Int,
)

@Entity(tableName = "run_names")
data class RunNameEntity(@PrimaryKey val key: String, val name: String) // key = "sessionId:startMs"

@Dao
interface SlopeDao {
    @Insert suspend fun insertSession(s: SessionEntity): Long
    @Update suspend fun updateSession(s: SessionEntity)
    @Query("SELECT * FROM sessions WHERE id=:id") suspend fun session(id: Long): SessionEntity?
    @Query("SELECT * FROM sessions WHERE id=:id") fun sessionFlow(id: Long): Flow<SessionEntity?>
    @Query("SELECT * FROM sessions WHERE active=1 ORDER BY startMs DESC LIMIT 1") suspend fun activeSession(): SessionEntity?
    @Query("SELECT * FROM sessions ORDER BY startMs DESC") fun sessions(): Flow<List<SessionEntity>>
    @Query("SELECT * FROM sessions ORDER BY startMs DESC") suspend fun allSessions(): List<SessionEntity>
    @Query("DELETE FROM sessions WHERE id=:id") suspend fun deleteSession(id: Long)
    @Query("DELETE FROM points WHERE sessionId=:id") suspend fun deletePoints(id: Long)
    @Query("DELETE FROM manual_segments WHERE sessionId=:id") suspend fun deleteManual(id: Long)
    @Insert suspend fun insertPoints(p: List<PointEntity>)
    @Query("SELECT * FROM points WHERE sessionId=:id ORDER BY timeMs") suspend fun points(id: Long): List<PointEntity>
    @Query("SELECT * FROM points WHERE sessionId=:id ORDER BY timeMs DESC LIMIT :n") suspend fun lastPoints(id: Long, n: Int): List<PointEntity>
    @Insert suspend fun insertManual(m: ManualSegEntity)
    @Query("SELECT * FROM manual_segments WHERE sessionId=:id ORDER BY id") suspend fun manual(id: Long): List<ManualSegEntity>
    @Upsert suspend fun upsertName(n: RunNameEntity)
    @Query("SELECT * FROM run_names WHERE `key` LIKE :prefix || ':%'") suspend fun names(prefix: Long): List<RunNameEntity>
}

@Database(entities = [SessionEntity::class, PointEntity::class, ManualSegEntity::class, RunNameEntity::class], version = 1, exportSchema = false)
abstract class SlopeDb : RoomDatabase() { abstract fun dao(): SlopeDao }
