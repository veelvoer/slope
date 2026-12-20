package be.veelvoer.slope.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.R
import be.veelvoer.slope.data.Day
import be.veelvoer.slope.data.Settings
import be.veelvoer.slope.domain.*
import be.veelvoer.slope.domain.stats.RunBadge
import be.veelvoer.slope.domain.stats.Geo
import be.veelvoer.slope.ui.*
import be.veelvoer.slope.ui.components.*
import be.veelvoer.slope.ui.theme.StateColors
import kotlinx.coroutines.launch
import kotlin.math.atan2

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DayScreen(vm: DayViewModel, settings: Settings, onBack: () -> Unit, onDeleted: () -> Unit, onOpenMap: () -> Unit) {
    val day by vm.day.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = day
    var menu by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selSeg by remember { mutableIntStateOf(-1) }
    var selRun by remember { mutableIntStateOf(-1) }
    Scaffold(containerColor = MaterialTheme.colorScheme.surface, contentWindowInsets = WindowInsets.safeDrawing, topBar = {
        TopAppBar(title = { Text(d?.session?.name?.ifBlank { null } ?: d?.session?.startMs?.let { Fmt.date(it) } ?: "") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
            actions = {
                if (d != null) {
                    IconButton(onClick = {
                        val labels = listOf(R.string.top_speed, R.string.runs, R.string.vertical, R.string.distance, R.string.ride_time, R.string.highest).map { ctx.getString(it) }
                        ShareCard.share(ctx, ShareCard.render(d, settings, d.session.name.ifBlank { ctx.getString(R.string.my_day) }, labels)) }) {
                        Icon(Icons.Filled.Share, stringResource(R.string.share_card)) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(stringResource(R.string.edit_day)) }, { menu = false; edit = true })
                        DropdownMenuItem({ Text(stringResource(R.string.export_gpx)) }, { menu = false; scope.launch { ShareCard.shareText(ctx, "slope-day.gpx", "application/gpx+xml", vm.gpx()) } })
                        DropdownMenuItem({ Text(stringResource(R.string.export_json)) }, { menu = false; scope.launch { ShareCard.shareText(ctx, "slope-day.json", "application/json", vm.json()) } })
                        DropdownMenuItem({ Text(stringResource(R.string.reset_corrections)) }, { menu = false; vm.resetManual() })
                        DropdownMenuItem({ Text(stringResource(R.string.delete_day)) }, { menu = false; confirmDelete = true })
                    }
                }
            })
    }) { pad ->
        if (d == null) { Box(Modifier.fillMaxSize().padding(pad), Alignment.Center) { LoadingIndicator(Modifier.size(96.dp)) }; return@Scaffold }
        val wide = LocalConfigurationWidth() >= 840
        if (wide) Row(Modifier.padding(pad).fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                overview(d, settings, selSeg, { selSeg = it }, vm)
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                mapAndCharts(d, settings, selSeg, onOpenMap)
                runsList(d, settings) { selRun = it }
            }
        } else LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            overview(d, settings, selSeg, { selSeg = it }, vm)
            mapAndCharts(d, settings, selSeg, onOpenMap)
            runsList(d, settings) { selRun = it }
        }
        if (selRun >= 0 && selRun < d.runs.size) RunSheet(d, selRun, settings, vm) { selRun = -1 }
        if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text(stringResource(R.string.delete_day)) },
            text = { Text(stringResource(R.string.delete_confirm)) },
            confirmButton = { TextButton({ vm.delete(onDeleted) }) { Text(stringResource(R.string.delete_day)) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
        if (edit) EditDialog(d, { edit = false }) { n, r, w -> vm.meta(n, r, w); edit = false }
    }
}

@Composable private fun LocalConfigurationWidth() = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.overview(d: Day, s: Settings, sel: Int, onSel: (Int) -> Unit, vm: DayViewModel) {
    val t = d.totals
    item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val sub = listOf(Fmt.date(d.session.startMs), d.session.resort, d.session.weather).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.top_speed), Fmt.speed(t.topSpeedMps, s), Modifier.weight(1f), Fmt.speedUnit(s), MaterialTheme.colorScheme.secondary)
                StatTile(stringResource(R.string.runs), t.runs.toString(), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.vertical_down), Fmt.vert(t.descentM, s), Modifier.weight(1f))
                StatTile(stringResource(R.string.vertical_up), Fmt.vert(t.ascentM, s), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.distance), Fmt.dist(t.distanceM, s), Modifier.weight(1f))
                StatTile(stringResource(R.string.avg_speed), Fmt.speed(t.avgRideSpeedMps, s), Modifier.weight(1f), Fmt.speedUnit(s))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.ride_time), Fmt.durShort(t.rideMs), Modifier.weight(1f), accent = StateColors.ride)
                StatTile(stringResource(R.string.lift_time), Fmt.durShort(t.liftMs), Modifier.weight(1f), accent = StateColors.lift)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.pause_time), Fmt.durShort(t.pauseMs), Modifier.weight(1f), accent = StateColors.pause)
                StatTile(stringResource(R.string.lifts), t.lifts.toString(), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.highest), Fmt.alt(t.maxAltM, s), Modifier.weight(1f))
                StatTile(stringResource(R.string.lowest), Fmt.alt(t.minAltM, s), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.active_ratio), "${(t.activeRatio * 100).toInt()}", Modifier.weight(1f), "%")
                StatTile(stringResource(R.string.calories), t.calories.toString(), Modifier.weight(1f), "kcal")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile(stringResource(R.string.max_g), "%.1f".format(t.maxG), Modifier.weight(1f), "G")
                StatTile(stringResource(R.string.airtime), "%.1f".format(t.airtimeMs / 1000.0), Modifier.weight(1f), "s · ${t.jumps} ${stringResource(R.string.jumps).lowercase()}")
            }
        }
    }
    item { SectionTitle(stringResource(R.string.timeline)) }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Timeline(d.points, d.segments, sel, onSel)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActivityState.entries.forEach { st ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(StateColors.of(st))); Spacer(Modifier.width(6.dp))
                        Text(stateLabel(st), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (sel in d.segments.indices) SegmentCard(d, sel, s, vm)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SegmentCard(d: Day, i: Int, s: Settings, vm: DayViewModel) {
    val seg = d.segments[i]
    val a = d.points[seg.startIdx]; val b = d.points[seg.endIdx]
    Card(colors = CardDefaults.cardColors(containerColor = StateColors.of(seg.state).copy(alpha = 0.18f)), shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${stateLabel(seg.state)} · ${Fmt.time(a.timeMs)}–${Fmt.time(b.timeMs)} · ${Fmt.durShort(b.timeMs - a.timeMs + 1000)}", style = MaterialTheme.typography.titleLarge)
            val conf = d.points.subList(seg.startIdx, seg.endIdx + 1).map { it.confidence }.average()
            Text(stringResource(R.string.confidence_avg, (conf * 100).toInt()) + (if (seg.manual) " · " + stringResource(R.string.manual) else ""), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.relabel_as), style = MaterialTheme.typography.labelLarge)
            val labels = ActivityState.entries.map { stateLabel(it) }
            ButtonGroup(overflowIndicator = {}) {
                ActivityState.entries.forEachIndexed { k, st ->
                    toggleableItem(checked = seg.state == st, label = labels[k], onCheckedChange = { vm.relabel(a.timeMs, b.timeMs, st) }, weight = 1f)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.mapAndCharts(d: Day, s: Settings, selSeg: Int, onOpenMap: () -> Unit) {
    item { SectionTitle(stringResource(R.string.map)) }
    item {
        var mode by remember { mutableStateOf(MapColorMode.SPEED) }
        var tilt by remember { mutableStateOf(false) }
        val dark = isSystemInDarkTheme()
        val seg = d.segments.getOrNull(selSeg)
        val topIdx = d.points.indices.maxBy { d.points[it].speedMps }
        val hi = d.points.indices.maxBy { d.points[it].altM }; val lo = d.points.indices.minBy { d.points[it].altM }
        val markers = listOf(d.points[topIdx] to "#FF3B30", d.points[hi] to "#34C759", d.points[lo] to "#AF52DE").filter { it.first.lat != 0.0 }
            .map { Marker(it.first.lat, it.first.lon, it.second) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // static preview: never steals scroll gestures; tap (or the button) opens the full interactive map
            Box(Modifier.fillMaxWidth().height(300.dp).clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onOpenMap)) {
                TrackMap(seg?.let { d.points.subList(it.startIdx, it.endIdx + 1) } ?: d.points, markers, mode, tilt, dark, s.tiles, Modifier.fillMaxSize(), interactive = false)
            }
            Button(onClick = onOpenMap, Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Icon(Icons.Filled.OpenInFull, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.open_map), style = MaterialTheme.typography.titleMedium) }
            val lSpeed = stringResource(R.string.by_speed); val lState = stringResource(R.string.by_state); val l3d = stringResource(R.string.view_3d)
            ButtonGroup(overflowIndicator = {}) {
                toggleableItem(mode == MapColorMode.SPEED, lSpeed, { mode = MapColorMode.SPEED }, weight = 1f)
                toggleableItem(mode == MapColorMode.STATE, lState, { mode = MapColorMode.STATE }, weight = 1f)
                toggleableItem(tilt, l3d, { tilt = !tilt }, weight = 1f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Legend(Color(0xFFFF3B30), stringResource(R.string.top_speed)); Legend(Color(0xFF34C759), stringResource(R.string.highest)); Legend(Color(0xFFAF52DE), stringResource(R.string.lowest))
            }
        }
    }
    item { SectionTitle(stringResource(R.string.charts)) }
    item {
        val p = d.points
        val cs = MaterialTheme.colorScheme
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ChartBlock(stringResource(R.string.chart_speed) + " (${Fmt.speedUnit(s)})") { LineChart(p.map { it.speedMps * (if (s.imperial) 2.23694f else 3.6f) }, cs.primary, label = stringResource(R.string.chart_speed), minY = 0f) }
            ChartBlock(stringResource(R.string.chart_alt) + (if (s.imperial) " (ft)" else " (m)")) { LineChart(p.map { (it.altM * (if (s.imperial) 3.28084 else 1.0)).toFloat() }, cs.tertiary, label = stringResource(R.string.chart_alt)) }
            ChartBlock(stringResource(R.string.chart_slope) + " (°)") { LineChart(slopeSeries(p), cs.secondary, label = stringResource(R.string.chart_slope)) }
            ChartBlock(stringResource(R.string.chart_g) + " (G)") { LineChart(p.map { it.gForce }, cs.error, label = stringResource(R.string.chart_g), minY = 0f) }
            if (p.any { it.batteryPct >= 0 }) ChartBlock(stringResource(R.string.chart_battery) + " (%)") { LineChart(p.map { it.batteryPct.coerceAtLeast(0).toFloat() }, cs.outline, label = stringResource(R.string.chart_battery), minY = 0f, maxY = 100f) }
            if (p.any { it.heartRate > 0 }) ChartBlock(stringResource(R.string.chart_hr) + " (bpm)") { LineChart(p.map { it.heartRate.toFloat() }, Color(0xFFE53935), label = stringResource(R.string.chart_hr)) }
        }
    }
}

@Composable private fun Legend(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(6.dp)); Text(t, style = MaterialTheme.typography.labelMedium) }

@Composable private fun ChartBlock(title: String, chart: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Spacer(Modifier.height(8.dp)); chart() }
    }
}

/** Slope angle (deg, positive = downhill) over a ~6 s window. */
fun slopeSeries(p: List<TrackPoint>): List<Float> = p.indices.map { i ->
    val a = p[(i - 3).coerceAtLeast(0)]; val b = p[(i + 3).coerceAtMost(p.lastIndex)]
    val dist = Geo.distM(a.lat, a.lon, b.lat, b.lon)
    if (dist < 4.0 || a.lat == 0.0) 0f else Math.toDegrees(atan2(a.altM - b.altM, dist)).toFloat().coerceIn(-60f, 60f)
}

private fun LazyListScope.runsList(d: Day, s: Settings, onOpen: (Int) -> Unit) {
    item { SectionTitle(pluralStringResource(R.plurals.runs_title, d.runs.size, d.runs.size)) }
    items(d.runs.size) { i ->
        val (seg, r) = d.runs[i]
        val name = d.names[d.points[seg.startIdx].timeMs]
        Card(onClick = { onOpen(i) }, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.titleLarge) } }
                Column(Modifier.weight(1f)) {
                    Text(name ?: stringResource(R.string.run_n, i + 1), style = MaterialTheme.typography.titleMedium)
                    Text("${Fmt.speed(r.topSpeedMps, s)} ${Fmt.speedUnit(s)} · ↓${Fmt.vert(r.verticalDropM, s)} · ${Fmt.dist(r.distanceM, s)}", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { d.badges[i].orEmpty().forEach { Badge(it) } }
                }
            }
        }
    }
}

@Composable fun Badge(b: RunBadge) = AssistChip({}, { Text(stringResource(when (b) {
    RunBadge.FASTEST -> R.string.badge_fastest; RunBadge.LONGEST -> R.string.badge_longest
    RunBadge.STEEPEST -> R.string.badge_steepest; RunBadge.BIGGEST_DROP -> R.string.badge_drop }), style = MaterialTheme.typography.labelSmall) },
    leadingIcon = { Icon(Icons.Filled.EmojiEvents, null, Modifier.size(16.dp)) })

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunSheet(d: Day, i: Int, s: Settings, vm: DayViewModel, onDismiss: () -> Unit) {
    val (seg, r) = d.runs[i]
    val start = d.points[seg.startIdx]
    var name by remember(i) { mutableStateOf(d.names[start.timeMs] ?: "") }
    var split by remember(i) { mutableFloatStateOf(0.5f) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.run_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { IconButton({ vm.rename(start.timeMs, name) }) { Icon(Icons.Filled.Check, stringResource(R.string.save)) } })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) { d.badges[i].orEmpty().forEach { Badge(it) } }
            }
            item {
                val rows = listOf(
                    R.string.top_speed to "${Fmt.speed(r.topSpeedMps, s)} ${Fmt.speedUnit(s)}",
                    R.string.avg_speed to "${Fmt.speed(r.avgSpeedMps, s)} ${Fmt.speedUnit(s)}",
                    R.string.distance to Fmt.dist(r.distanceM, s), R.string.vertical_down to Fmt.vert(r.verticalDropM, s),
                    R.string.duration to Fmt.dur(r.durationMs), R.string.max_slope to "%.0f°".format(r.maxSlopeDeg),
                    R.string.avg_slope to "%.0f°".format(r.avgSlopeDeg), R.string.max_g to "%.1f G".format(r.maxG),
                    R.string.airtime to "%.1f s · %d".format(r.airtimeMs / 1000.0, r.jumps), R.string.turns to r.turns.toString(),
                    R.string.start_alt to Fmt.alt(r.startAltM, s), R.string.end_alt to Fmt.alt(r.endAltM, s))
                rows.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (l, v) -> StatTile(stringResource(l), v, Modifier.weight(1f)) }
                    }
                }
                Text(stringResource(R.string.top_speed_at, Fmt.time(d.points[r.topSpeedIdx].timeMs)), style = MaterialTheme.typography.bodyMedium)
            }
            item {
                val topP = d.points[r.topSpeedIdx]
                Box(Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.extraLarge)) {
                    TrackMap(d.points.subList(seg.startIdx, seg.endIdx + 1), listOfNotNull(topP.takeIf { it.lat != 0.0 }?.let { Marker(it.lat, it.lon, "#FF3B30") }),
                        MapColorMode.SPEED, false, isSystemInDarkTheme(), s.tiles, Modifier.fillMaxSize(), interactive = false)
                }
            }
            item {
                LineChart(d.points.subList(seg.startIdx, seg.endIdx + 1).map { it.speedMps * (if (s.imperial) 2.23694f else 3.6f) },
                    MaterialTheme.colorScheme.primary, label = stringResource(R.string.chart_speed), minY = 0f,
                    mark = r.topSpeedIdx - seg.startIdx)
            }
            item {
                Text(stringResource(R.string.split_run), style = MaterialTheme.typography.titleMedium)
                Slider(split, { split = it })
                val idx = seg.startIdx + ((seg.endIdx - seg.startIdx) * split).toInt()
                FilledTonalButton(onClick = {
                    vm.relabel(d.points[idx].timeMs, d.points[(idx + 2).coerceAtMost(d.points.lastIndex)].timeMs, ActivityState.PAUSE); onDismiss() },
                    modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.split_here, Fmt.time(d.points[idx].timeMs))) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun EditDialog(d: Day, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var n by remember { mutableStateOf(d.session.name) }; var r by remember { mutableStateOf(d.session.resort) }; var w by remember { mutableStateOf(d.session.weather) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.edit_day)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(n, { n = it }, label = { Text(stringResource(R.string.day_name)) }, singleLine = true)
            OutlinedTextField(r, { r = it }, label = { Text(stringResource(R.string.resort)) }, singleLine = true)
            OutlinedTextField(w, { w = it }, label = { Text(stringResource(R.string.weather_note)) }, singleLine = true)
        } }, confirmButton = { TextButton({ onSave(n, r, w) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
}
