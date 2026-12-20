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
import kotlinx.coroutines.ensureActive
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

private val SPEED_BINS = 12
private val speedPalette = Array(SPEED_BINS + 1) { hex(speedColor(it / SPEED_BINS.toFloat(), 1f)) }
private val statePalette = ActivityState.entries.map { st -> StateColors.of(st).let { c -> hex(AColor.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())) } }

/** GeoJSON for the track: consecutive points of the same colour bin become one line. Cheap (no per-point strings) and cancellable. */
fun trackFeatures(pts: List<TrackPoint>, mode: MapColorMode, checkCancelled: () -> Unit = {}): FeatureCollection {
    val all = pts.filter { it.gpsValid && it.lat != 0.0 }
    val step = (all.size / 3000).coerceAtLeast(1) // keep the GeoJSON light on 10 h days
    val gps = if (step == 1) all else all.filterIndexed { i, _ -> i % step == 0 || i == all.lastIndex }
    if (gps.size < 2) return FeatureCollection.fromFeatures(emptyList<Feature>())
    val max = gps.maxOf { it.speedMps }.coerceAtLeast(1f)
    val feats = ArrayList<Feature>()
    fun bin(p: TrackPoint) = if (mode == MapColorMode.STATE) p.state.ordinal else ((p.speedMps / max) * SPEED_BINS).toInt().coerceIn(0, SPEED_BINS)
    fun colorOf(b: Int) = if (mode == MapColorMode.STATE) statePalette[b] else speedPalette[b]
    var curBin = bin(gps[0]); var cur = ArrayList<Point>(); cur.add(Point.fromLngLat(gps[0].lon, gps[0].lat))
    for (k in 1 until gps.size) {
        if (k % 500 == 0) checkCancelled()
        val p = gps[k]; val b = bin(p); val pt = Point.fromLngLat(p.lon, p.lat)
        cur.add(pt)
        if (b != curBin) { // close this piece at the shared boundary point, start the next one from it
            feats += Feature.fromGeometry(LineString.fromLngLats(cur)).also { it.addStringProperty("color", colorOf(curBin)) }
            cur = arrayListOf(pt); curBin = b
        }
    }
    if (cur.size >= 2) feats += Feature.fromGeometry(LineString.fromLngLats(cur)).also { it.addStringProperty("color", colorOf(curBin)) }
    return FeatureCollection.fromFeatures(feats)
}

enum class MapBase { STREET, TOPO }

private fun styleJson(dark: Boolean, tiles: Boolean, base: MapBase): String {
    val bg = if (dark) "#0F1720" else "#EAF1F8"
    val url = if (base == MapBase.TOPO) "https://tile.opentopomap.org/{z}/{x}/{y}.png" else "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
    val attr = if (base == MapBase.TOPO) "© OpenTopoMap (CC-BY-SA), © OpenStreetMap contributors" else "© OpenStreetMap contributors"
    val raster = if (!tiles) "" else """,
 {"id":"base","type":"raster","source":"base","paint":{"raster-brightness-max":${if (dark) 0.55 else 1.0},"raster-saturation":${if (dark) -0.4 else -0.1}}}"""
    val src = if (!tiles) "{}" else """{"base":{"type":"raster","tileSize":256,"maxzoom":${if (base == MapBase.TOPO) 17 else 19},"attribution":"$attr","tiles":["$url"]}}"""
    return """{"version":8,"sources":$src,"layers":[{"id":"bg","type":"background","paint":{"background-color":"$bg"}}$raster]}"""
}

private fun Style.addTrackLayers(dark: Boolean) {
    addSource(GeoJsonSource("track", FeatureCollection.fromFeatures(emptyList<Feature>())))
    addLayer(LineLayer("track-casing", "track").withProperties(lineColor(if (dark) "#000000" else "#FFFFFF"), lineWidth(10f), lineOpacity(0.65f), lineCap("round"), lineJoin("round")))
    addLayer(LineLayer("track-line", "track").withProperties(lineColor(Expression.get("color")), lineWidth(6f), lineCap("round"), lineJoin("round")))
    addSource(GeoJsonSource("markers", FeatureCollection.fromFeatures(emptyList<Feature>())))
    addLayer(CircleLayer("markers-l", "markers").withProperties(circleColor(Expression.get("color")), circleRadius(11f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3.5f)))
    addSource(GeoJsonSource("cursor", FeatureCollection.fromFeatures(emptyList<Feature>())))
    addLayer(CircleLayer("cursor-halo", "cursor").withProperties(circleColor("#FFFFFF"), circleRadius(17f), circleOpacity(0.9f)))
    addLayer(CircleLayer("cursor-l", "cursor").withProperties(circleColor("#1E88FF"), circleRadius(11f), circleStrokeColor("#0B2A5B"), circleStrokeWidth(3f)))
}

/** Keeps the MapView lifecycle in sync with the host lifecycle. */
@Composable
private fun rememberMapView(onReady: (org.maplibre.android.maps.MapLibreMap) -> Unit): MapView {
    val ctx = LocalContext.current
    val mapView = remember { MapLibre.getInstance(ctx); MapView(ctx).also { it.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> when (e) {
            Lifecycle.Event.ON_START -> mapView.onStart(); Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause(); Lifecycle.Event.ON_STOP -> mapView.onStop()
            else -> {} } }
        lifecycle.addObserver(obs)
        mapView.onCreate(null)
        // a Compose host starts after onCreate: replay the current state
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        mapView.getMapAsync(onReady)
        onDispose { lifecycle.removeObserver(obs); mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
    }
    return mapView
}

/**
 * Track map. Style is created once per (theme, base, tiles); data is pushed into sources afterwards,
 * so recomposition never reloads the map. [interactive] = false makes it a static preview (so it never
 * steals scroll gestures from the page). [cursor] draws a position marker, [onPick] receives the index
 * (into [points]) nearest to a tap.
 */
@Composable
fun TrackMap(points: List<TrackPoint>, markers: List<Marker>, mode: MapColorMode, tilt: Boolean, dark: Boolean, tiles: Boolean,
             modifier: Modifier = Modifier, base: MapBase = MapBase.STREET, interactive: Boolean = true,
             cursor: TrackPoint? = null, fitSignal: Int = 0, onPick: ((Int) -> Unit)? = null) {
    var map by remember { mutableStateOf<org.maplibre.android.maps.MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val mapView = rememberMapView { m -> map = m; m.uiSettings.isLogoEnabled = false; m.uiSettings.isAttributionEnabled = interactive
        m.uiSettings.isCompassEnabled = false; m.uiSettings.isRotateGesturesEnabled = true }
    val pts by rememberUpdatedState(points)
    val pick by rememberUpdatedState(onPick)
    LaunchedEffect(map, dark, tiles, base) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromJson(styleJson(dark, tiles, base))) { st -> st.addTrackLayers(dark); style = st }
    }
    LaunchedEffect(map, interactive) { map?.uiSettings?.setAllGesturesEnabled(interactive) }
    LaunchedEffect(map) {
        map?.addOnMapClickListener { ll ->
            val cb = pick ?: return@addOnMapClickListener false
            val p = pts; if (p.isEmpty()) return@addOnMapClickListener false
            val proj = map!!.projection; val tap = proj.toScreenLocation(ll)
            var best = -1; var bd = Double.MAX_VALUE
            val step = (p.size / 4000).coerceAtLeast(1)
            for (i in p.indices step step) { val q = p[i]; if (q.lat == 0.0) continue
                val sp = proj.toScreenLocation(LatLng(q.lat, q.lon)); val dx = (sp.x - tap.x).toDouble(); val dy = (sp.y - tap.y).toDouble()
                val d = dx * dx + dy * dy; if (d < bd) { bd = d; best = i } }
            if (best >= 0 && bd < 70.0 * 70.0 * 4) { cb(best); true } else false
        }
    }
    LaunchedEffect(style, points, mode) {
        val st = style ?: return@LaunchedEffect
        val fc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { trackFeatures(points, mode) { ensureActive() } } // 10 h days: never on the UI thread
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { (st.getSource("track") as? GeoJsonSource)?.setGeoJson(fc); map?.triggerRepaint() }
    }
    LaunchedEffect(style, markers) { style?.let { st -> (st.getSource("markers") as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(
        markers.map { m -> Feature.fromGeometry(Point.fromLngLat(m.lon, m.lat)).also { it.addStringProperty("color", m.color) } })) } }
    LaunchedEffect(style, cursor) { style?.let { st -> (st.getSource("cursor") as? GeoJsonSource)?.setGeoJson(
        if (cursor != null && cursor.lat != 0.0) FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(cursor.lon, cursor.lat))) else FeatureCollection.fromFeatures(emptyList<Feature>())) } }
    LaunchedEffect(style, fitSignal, points.size, tilt) {
        val m = map ?: return@LaunchedEffect; style ?: return@LaunchedEffect
        val ll = points.filter { it.gpsValid && it.lat != 0.0 }.map { LatLng(it.lat, it.lon) }
        if (ll.size >= 2) {
            val b = LatLngBounds.Builder().includes(ll).build()
            m.easeCamera(CameraUpdateFactory.newLatLngBounds(b, 90, 90, 90, if (interactive) 640 else 90), 500); m.triggerRepaint()
            if (tilt) { kotlinx.coroutines.delay(550); m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(b.center).tilt(62.0).zoom(m.cameraPosition.zoom - 0.3).build()), 700) }
        }
    }
    LaunchedEffect(cursor, tilt) { val c = cursor; val m = map
        if (c != null && c.lat != 0.0 && m != null && interactive) {
            val visible = m.projection.visibleRegion.latLngBounds
            if (!visible.contains(LatLng(c.lat, c.lon))) m.easeCamera(CameraUpdateFactory.newLatLng(LatLng(c.lat, c.lon)), 300) } }
    AndroidView(modifier = modifier, factory = { mapView })
}

/** Live map for the recording screen: follows the current position and extends the trail. */
@Composable
fun LiveMap(trail: List<TrackPoint>, lat: Double, lon: Double, dark: Boolean, tiles: Boolean, modifier: Modifier = Modifier,
            interactive: Boolean = false, follow: Boolean = true, base: MapBase = MapBase.STREET, zoom: Double = 15.5) {
    var map by remember { mutableStateOf<org.maplibre.android.maps.MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val mapView = rememberMapView { m -> map = m; m.uiSettings.isLogoEnabled = false; m.uiSettings.isCompassEnabled = false }
    LaunchedEffect(map, dark, tiles, base) {
        val m = map ?: return@LaunchedEffect; style = null
        m.setStyle(Style.Builder().fromJson(styleJson(dark, tiles, base))) { st -> st.addTrackLayers(dark); style = st }
    }
    LaunchedEffect(map, interactive) { map?.uiSettings?.setAllGesturesEnabled(interactive) }
    LaunchedEffect(style, trail.size) {
        val st = style ?: return@LaunchedEffect
        val fc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { trackFeatures(trail, MapColorMode.STATE) }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { (st.getSource("track") as? GeoJsonSource)?.setGeoJson(fc) }
    }
    LaunchedEffect(style, lat, lon, follow) {
        val st = style ?: return@LaunchedEffect
        if (lat != 0.0) {
            (st.getSource("cursor") as? GeoJsonSource)?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(lon, lat)))
            if (follow) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom), 900)
        }
    }
    AndroidView(modifier = modifier, factory = { mapView })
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

