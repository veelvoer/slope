package be.veelvoer.slope.ui

import android.content.Context
import android.graphics.Color as AColor
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.domain.TrackPoint
import be.veelvoer.slope.ui.theme.StateColors
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

enum class MapColorMode { SPEED, STATE }

/** Speed gradient: blue (slow) -> green -> yellow -> red (fast). */
fun speedColor(v: Float, max: Float): Int {
    val t = (v / max.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val hsv = floatArrayOf(240f - 240f * t, 0.85f, 0.95f)
    return AColor.HSVToColor(hsv)
}
private fun hex(c: Int) = String.format("#%06X", 0xFFFFFF and c)

data class Marker(val lat: Double, val lon: Double, val color: String)

fun trackFeatures(pts: List<TrackPoint>, mode: MapColorMode): FeatureCollection {
    val gps = pts.filter { it.gpsValid && it.lat != 0.0 }
    if (gps.size < 2) return FeatureCollection.fromFeatures(emptyList<Feature>())
    val max = gps.maxOf { it.speedMps }
    val feats = ArrayList<Feature>()
    var cur = ArrayList<Point>(); var curColor = ""
    fun colorOf(p: TrackPoint) = if (mode == MapColorMode.STATE) {
        val c = StateColors.of(p.state); hex(AColor.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt()))
    } else hex(speedColor((p.speedMps / max * 12).toInt() / 12f * max, max)) // 12 bins keep the feature count low
    for (p in gps) {
        val c = colorOf(p)
        if (c != curColor && cur.size >= 1) {
            cur.add(Point.fromLngLat(p.lon, p.lat))
            if (cur.size >= 2) feats += Feature.fromGeometry(LineString.fromLngLats(cur)).also { it.addStringProperty("color", curColor) }
            cur = arrayListOf(Point.fromLngLat(p.lon, p.lat))
        } else if (cur.isEmpty()) cur.add(Point.fromLngLat(p.lon, p.lat))
        curColor = c; cur.add(Point.fromLngLat(p.lon, p.lat))
    }
    if (cur.size >= 2) feats += Feature.fromGeometry(LineString.fromLngLats(cur)).also { it.addStringProperty("color", curColor) }
    return FeatureCollection.fromFeatures(feats)
}

private fun styleJson(dark: Boolean, tiles: Boolean): String {
    val bg = if (dark) "#0F1720" else "#EAF1F8"
    val raster = if (!tiles) "" else """,
 {"id":"osm","type":"raster","source":"osm","paint":{"raster-brightness-max":${if (dark) 0.5 else 1.0},"raster-saturation":${if (dark) -0.4 else -0.2}}}"""
    val src = if (!tiles) "{}" else """{"osm":{"type":"raster","tileSize":256,"maxzoom":19,"attribution":"© OpenStreetMap contributors","tiles":["https://tile.openstreetmap.org/{z}/{x}/{y}.png"]}}"""
    return """{"version":8,"sources":$src,"layers":[{"id":"bg","type":"background","paint":{"background-color":"$bg"}}$raster]}"""
}

@Composable
fun TrackMap(points: List<TrackPoint>, markers: List<Marker>, mode: MapColorMode, tilt: Boolean, dark: Boolean, tiles: Boolean,
             highlight: IntRange? = null, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val mapView = remember { MapLibre.getInstance(ctx); MapView(ctx) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> when (e) {
            Lifecycle.Event.ON_START -> mapView.onStart(); Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP -> mapView.onStop()
            else -> {} } }
        lifecycle.addObserver(obs)
        mapView.onCreate(null)
        onDispose { lifecycle.removeObserver(obs); mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }
    val fc = remember(points, mode, highlight) {
        trackFeatures(if (highlight != null) points.slice(highlight.first.coerceAtLeast(0)..highlight.last.coerceAtMost(points.lastIndex)) else points, mode) }
    AndroidView(modifier = modifier, factory = { mapView }, update = { mv ->
        mv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        mv.getMapAsync { map ->
            map.uiSettings.isLogoEnabled = false
            map.setStyle(Style.Builder().fromJson(styleJson(dark, tiles))) { style ->
                style.addSource(GeoJsonSource("track", fc))
                style.addLayer(LineLayer("track-casing", "track").withProperties(lineColor(if (dark) "#000000" else "#FFFFFF"), lineWidth(9f), lineOpacity(0.6f), lineCap("round"), lineJoin("round")))
                style.addLayer(LineLayer("track-line", "track").withProperties(lineColor(Expression.get("color")), lineWidth(5.5f), lineCap("round"), lineJoin("round")))
                val mf = FeatureCollection.fromFeatures(markers.map { m -> Feature.fromGeometry(Point.fromLngLat(m.lon, m.lat)).also { it.addStringProperty("color", m.color) } })
                style.addSource(GeoJsonSource("markers", mf))
                style.addLayer(CircleLayer("markers-l", "markers").withProperties(circleColor(Expression.get("color")), circleRadius(10f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)))
                val ll = points.filter { it.gpsValid && it.lat != 0.0 }.map { LatLng(it.lat, it.lon) }
                if (ll.size >= 2) {
                    val b = LatLngBounds.Builder().includes(ll).build()
                    map.easeCamera(CameraUpdateFactory.newLatLngBounds(b, 80), 600)
                    if (tilt) map.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(b.center).tilt(60.0).zoom(map.cameraPosition.zoom).build()), 800)
                }
            }
        }
    })
}

/** Offline fallback: plain track on a dark/light canvas (used if the map can't be created). */
@Composable
fun PlainTrack(points: List<TrackPoint>, mode: MapColorMode, bg: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(bg)
        val g = points.filter { it.gpsValid && it.lat != 0.0 }
        if (g.size < 2) return@Canvas
        val minLat = g.minOf { it.lat }; val maxLat = g.maxOf { it.lat }; val minLon = g.minOf { it.lon }; val maxLon = g.maxOf { it.lon }
        val cosL = Math.cos(Math.toRadians((minLat + maxLat) / 2))
        val w = ((maxLon - minLon) * cosL).coerceAtLeast(1e-6); val h = (maxLat - minLat).coerceAtLeast(1e-6)
        val sc = minOf((size.width * 0.9f) / w, (size.height * 0.9f) / h).toFloat()
        val ox = (size.width - (w * sc).toFloat()) / 2; val oy = (size.height - (h * sc).toFloat()) / 2
        fun pt(p: TrackPoint) = Offset(ox + ((p.lon - minLon) * cosL * sc).toFloat(), size.height - oy - ((p.lat - minLat) * sc).toFloat())
        val max = g.maxOf { it.speedMps }
        for (i in 1 until g.size) drawLine(
            if (mode == MapColorMode.STATE) StateColors.of(g[i].state) else Color(speedColor(g[i].speedMps, max)),
            pt(g[i - 1]), pt(g[i]), 7f, StrokeCap.Round)
    }
}

/** Live map for the recording screen: follows the current position and extends the trail without reloading the style. */
@Composable
fun LiveMap(trail: List<TrackPoint>, lat: Double, lon: Double, dark: Boolean, tiles: Boolean, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val mapView = remember { MapLibre.getInstance(ctx); MapView(ctx) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var style by remember { mutableStateOf<Style?>(null) }
    var map by remember { mutableStateOf<org.maplibre.android.maps.MapLibreMap?>(null) }
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> when (e) {
            Lifecycle.Event.ON_START -> mapView.onStart(); Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP -> mapView.onStop()
            else -> {} } }
        lifecycle.addObserver(obs)
        mapView.onCreate(null)
        mapView.getMapAsync { m ->
            map = m; m.uiSettings.isLogoEnabled = false
            m.setStyle(Style.Builder().fromJson(styleJson(dark, tiles))) { st ->
                st.addSource(GeoJsonSource("track", FeatureCollection.fromFeatures(emptyList<Feature>())))
                st.addLayer(LineLayer("track-casing", "track").withProperties(lineColor(if (dark) "#000000" else "#FFFFFF"), lineWidth(9f), lineOpacity(0.6f), lineCap("round"), lineJoin("round")))
                st.addLayer(LineLayer("track-line", "track").withProperties(lineColor(Expression.get("color")), lineWidth(5.5f), lineCap("round"), lineJoin("round")))
                st.addSource(GeoJsonSource("me", FeatureCollection.fromFeatures(emptyList<Feature>())))
                st.addLayer(CircleLayer("me-l", "me").withProperties(circleColor("#1E88FF"), circleRadius(11f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(4f)))
                style = st
            }
        }
        onDispose { lifecycle.removeObserver(obs); mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }
    LaunchedEffect(style, trail.size, lat, lon) {
        val st = style ?: return@LaunchedEffect
        (st.getSource("track") as? GeoJsonSource)?.setGeoJson(trackFeatures(trail, MapColorMode.STATE))
        if (lat != 0.0) {
            (st.getSource("me") as? GeoJsonSource)?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(lon, lat)))
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 15.5), 900)
        }
    }
    AndroidView(modifier = modifier, factory = { mapView.also { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } })
}
