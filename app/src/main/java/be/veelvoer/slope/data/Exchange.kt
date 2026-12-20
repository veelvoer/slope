package be.veelvoer.slope.data

import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.TrackPoint
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ExportSession(
    val name: String, val resort: String, val weather: String, val startMs: Long, val endMs: Long, val demo: Boolean,
    /** [timeMs, lat, lon, alt, speed, vib, g, state, conf, gps, air, jumps, turns, battery, hr] */
    val points: List<List<Double>>,
    val manual: List<List<Long>>, // [startMs,endMs,state]
)

@Serializable
data class ExportFile(val app: String = "slope", val version: Int = 1, val profileName: String = "", val sessions: List<ExportSession>)

@Singleton
class Exchange @Inject constructor(private val repo: Repo, private val settings: SettingsRepo) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exportJson(ids: List<Long>? = null, profileName: String = ""): String {
        val list = repo.allSessions().filter { !it.active && (ids == null || it.id in ids) }
        val ex = list.map { s ->
            ExportSession(s.name, s.resort, s.weather, s.startMs, s.endMs, s.demo,
                repo.allPointsOf(s.id).map { p -> listOf(p.timeMs.toDouble(), p.lat, p.lon, p.altM, p.speedMps.toDouble(), p.vibration.toDouble(),
                    p.gForce.toDouble(), p.state.ordinal.toDouble(), p.confidence.toDouble(), if (p.gpsValid) 1.0 else 0.0,
                    p.airMs.toDouble(), p.jumps.toDouble(), p.turns.toDouble(), p.batteryPct.toDouble(), p.heartRate.toDouble()) },
                repo.manualOf(s.id).map { listOf(it.startMs, it.endMs, it.state.toLong()) })
        }
        return json.encodeToString(ExportFile.serializer(), ExportFile(profileName = profileName, sessions = ex))
    }

    /** Returns number of imported sessions. Sessions that already exist (same start time) are skipped. */
    suspend fun importJson(text: String): Int {
        val f = json.decodeFromString(ExportFile.serializer(), text)
        val have = repo.allSessions().map { it.startMs }.toSet()
        var n = 0
        for (s in f.sessions) {
            if (s.startMs in have || s.points.isEmpty()) continue
            val id = repo.insertSessionRaw(SessionEntity(startMs = s.startMs, endMs = s.endMs, name = s.name, resort = s.resort,
                weather = s.weather, demo = s.demo, active = false))
            repo.addPoints(id, s.points.map { a ->
                TrackPoint(a[0].toLong(), a[1], a[2], a[3], a[4].toFloat(), a[5].toFloat(), a[6].toFloat(),
                    ActivityState.entries[a[7].toInt()], a[8].toFloat(), a[9] > 0.5, a[10].toInt(), a[11].toInt(), a[12].toInt(), a[13].toInt(), a[14].toInt())
            })
            s.manual.forEach { m -> repo.insertManualRaw(ManualSegEntity(0, id, m[0], m[1], m[2].toInt())) }
            repo.finalise(id, active = false)
            n++
        }
        return n
    }

    suspend fun exportGpx(id: Long): String {
        val s = repo.session(id)!!
        val pts = repo.allPointsOf(id)
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8"?>
<gpx version="1.1" creator="Slope" xmlns="http://www.topografix.com/GPX/1/1" xmlns:slope="https://github.com/veelvoer/slope">
<metadata><name>${esc(s.name.ifBlank { "Slope day" })}</name></metadata>
""")
        // one <trk> per state change so the file keeps lift / pause / ride
        var i = 0
        while (i < pts.size) {
            var j = i
            while (j + 1 < pts.size && pts[j + 1].state == pts[i].state) j++
            sb.append("<trk><name>${pts[i].state.name}</name><trkseg>\n")
            for (k in i..j) { val p = pts[k]
                if (p.lat == 0.0 && p.lon == 0.0) continue
                sb.append("<trkpt lat=\"${p.lat}\" lon=\"${p.lon}\"><ele>${"%.1f".format(Locale.US, p.altM)}</ele><time>${iso.format(Date(p.timeMs))}</time>" +
                    "<extensions><slope:speed>${"%.2f".format(Locale.US, p.speedMps)}</slope:speed></extensions></trkpt>\n") }
            sb.append("</trkseg></trk>\n")
            i = j + 1
        }
        return sb.append("</gpx>\n").toString()
    }
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
