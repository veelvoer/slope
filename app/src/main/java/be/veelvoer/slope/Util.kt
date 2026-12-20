package be.veelvoer.slope

import be.veelvoer.slope.data.Settings
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt

object Fmt {
    fun speed(mps: Float, s: Settings) = (mps * if (s.imperial) 2.23694f else 3.6f).roundToInt().toString()
    fun speedUnit(s: Settings) = if (s.imperial) "mph" else "km/h"
    fun dist(m: Double, s: Settings): String =
        if (s.imperial) { val mi = m / 1609.344; if (mi >= 0.1) "%.1f mi".format(mi) else "${(m * 3.28084).roundToInt()} ft" }
        else if (m >= 1000) "%.1f km".format(m / 1000) else "${m.roundToInt()} m"
    fun alt(m: Double, s: Settings) = if (s.imperial) "${(m * 3.28084).roundToInt()} ft" else "${m.roundToInt()} m"
    fun vert(m: Double, s: Settings) = alt(m, s)
    fun dur(ms: Long): String {
        val t = ms / 1000; val h = t / 3600; val m = (t % 3600) / 60; val sec = t % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
    fun durShort(ms: Long): String { val m = ms / 60000; return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }
    fun date(ms: Long): String = SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(Date(ms))
    fun time(ms: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
    /** Season = Aug..Jul; returns the starting year. */
    fun season(ms: Long): Int { val c = Calendar.getInstance().apply { timeInMillis = ms }; return if (c.get(Calendar.MONTH) >= Calendar.AUGUST) c.get(Calendar.YEAR) else c.get(Calendar.YEAR) - 1 }
}
