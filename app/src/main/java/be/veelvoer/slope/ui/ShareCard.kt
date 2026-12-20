package be.veelvoer.slope.ui

import android.content.Context
import android.content.Intent
import android.graphics.*
import androidx.core.content.FileProvider
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.data.Day
import be.veelvoer.slope.data.Settings
import java.io.File
import kotlin.math.cos

/** Renders the shareable day-summary image (1080x1350). */
object ShareCard {
    fun render(day: Day, s: Settings, title: String, labels: List<String>): Bitmap {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF0B2A5B.toInt(), 0xFF0A1118.toInt(), Shader.TileMode.CLAMP) })
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val dim = Paint(white).apply { color = 0xAAFFFFFF.toInt(); typeface = Typeface.DEFAULT }
        c.drawText("SLOPE", 70f, 120f, white.apply { textSize = 56f; letterSpacing = 0.2f })
        c.drawText(title, 70f, 200f, white.apply { textSize = 64f; letterSpacing = 0f })
        c.drawText(Fmt.date(day.session.startMs) + if (day.session.resort.isNotBlank()) " · ${day.session.resort}" else "", 70f, 255f, dim.apply { textSize = 38f })
        // route
        val g = day.points.filter { it.gpsValid && it.lat != 0.0 }
        val box = RectF(70f, 300f, w - 70f, 800f)
        c.drawRoundRect(box, 48f, 48f, Paint().apply { color = 0x22FFFFFF })
        if (g.size > 1) {
            val minLat = g.minOf { it.lat }; val maxLat = g.maxOf { it.lat }; val minLon = g.minOf { it.lon }; val maxLon = g.maxOf { it.lon }
            val cl = cos(Math.toRadians((minLat + maxLat) / 2))
            val tw = ((maxLon - minLon) * cl).coerceAtLeast(1e-6); val th = (maxLat - minLat).coerceAtLeast(1e-6)
            val sc = minOf((box.width() - 80) / tw, (box.height() - 80) / th)
            val ox = box.left + (box.width() - tw * sc).toFloat() / 2; val oy = box.top + (box.height() - th * sc).toFloat() / 2
            val max = g.maxOf { it.speedMps }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 9f; strokeCap = Paint.Cap.ROUND }
            for (i in 1 until g.size) {
                p.color = speedColor(g[i].speedMps, max)
                c.drawLine((ox + (g[i - 1].lon - minLon) * cl * sc).toFloat(), (box.bottom - (oy - box.top) - (g[i - 1].lat - minLat) * sc).toFloat(),
                    (ox + (g[i].lon - minLon) * cl * sc).toFloat(), (box.bottom - (oy - box.top) - (g[i].lat - minLat) * sc).toFloat(), p)
            }
        }
        val t = day.totals
        val tiles = listOf(
            labels[0] to "${Fmt.speed(t.topSpeedMps, s)} ${Fmt.speedUnit(s)}", labels[1] to "${t.runs}",
            labels[2] to Fmt.vert(t.descentM, s), labels[3] to Fmt.dist(t.distanceM, s),
            labels[4] to Fmt.durShort(t.rideMs), labels[5] to Fmt.alt(t.maxAltM, s))
        tiles.forEachIndexed { i, (l, v) ->
            val x = 70f + (i % 2) * 480f; val y = 860f + (i / 2) * 140f
            c.drawText(l.uppercase(), x, y, dim.apply { textSize = 30f })
            c.drawText(v, x, y + 70f, white.apply { textSize = 68f })
        }
        return bmp
    }

    private fun speedColor(v: Float, max: Float): Int =
        Color.HSVToColor(floatArrayOf(240f - 240f * (v / max.coerceAtLeast(1f)).coerceIn(0f, 1f), 0.8f, 1f))

    fun share(ctx: Context, bmp: Bitmap) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "slope-day.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    fun shareText(ctx: Context, name: String, mime: String, text: String) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, name); f.writeText(text)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
}
