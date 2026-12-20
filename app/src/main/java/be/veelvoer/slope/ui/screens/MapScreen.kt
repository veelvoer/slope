package be.veelvoer.slope.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.R
import be.veelvoer.slope.data.Day
import be.veelvoer.slope.data.Settings
import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.ui.*
import be.veelvoer.slope.ui.components.StateChip
import be.veelvoer.slope.ui.components.stateLabel

/** Full-screen, fully interactive map: pinch/pan/rotate, tap the track to inspect, scrub along it, focus a single run. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MapScreen(day: Day?, s: Settings, onBack: () -> Unit) {
    if (day == null) { Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator(Modifier.size(96.dp)) }; return }
    val dark = isSystemInDarkTheme()
    var run by remember { mutableIntStateOf(-1) }          // -1 = whole day
    var mode by remember { mutableStateOf(MapColorMode.SPEED) }
    var base by remember { mutableStateOf(MapBase.STREET) }
    var tilt by remember { mutableStateOf(false) }
    var fit by remember { mutableIntStateOf(0) }
    val shown = remember(run, day) { if (run in day.runs.indices) day.runs[run].first.let { day.points.subList(it.startIdx, it.endIdx + 1) } else day.points }
    var idx by remember(run) { mutableIntStateOf(-1) }
    val cur = shown.getOrNull(idx)
    val topIdx = shown.indices.maxBy { shown[it].speedMps }
    val hi = shown.indices.maxBy { shown[it].altM }; val lo = shown.indices.minBy { shown[it].altM }
    val markers = remember(shown) { listOf(shown[topIdx] to "#FF3B30", shown[hi] to "#34C759", shown[lo] to "#AF52DE").filter { it.first.lat != 0.0 }
        .map { Marker(it.first.lat, it.first.lon, it.second) } }
    Box(Modifier.fillMaxSize()) {
        TrackMap(shown, markers, mode, tilt, dark, s.tiles, Modifier.fillMaxSize(), base, true, cur, fit) { idx = it }
        // top bar
        Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(12.dp), verticalAlignment = Alignment.Top) {
            FilledIconButton(onBack, Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.End) {
                FilledTonalIconButton({ fit++ }, Modifier.size(56.dp)) { Icon(Icons.Filled.CenterFocusStrong, stringResource(R.string.fit_track)) }
                FilledTonalIconButton({ base = if (base == MapBase.STREET) MapBase.TOPO else MapBase.STREET }, Modifier.size(56.dp)) { Icon(Icons.Filled.Layers, stringResource(R.string.map_layer)) }
                FilledTonalIconButton({ mode = if (mode == MapColorMode.SPEED) MapColorMode.STATE else MapColorMode.SPEED }, Modifier.size(56.dp)) { Icon(Icons.Filled.Palette, stringResource(R.string.map_color)) }
                FilledTonalIconToggleButton(tilt, { tilt = it }, Modifier.size(56.dp)) { Icon(Icons.Filled.Terrain, stringResource(R.string.view_3d)) }
            }
        }
        // bottom panel
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().widthIn(max = 720.dp), shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp)),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f), tonalElevation = 6.dp) {
            Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(run < 0, { run = -1; fit++ }, { Text(stringResource(R.string.whole_day)) })
                    day.runs.indices.forEach { i -> FilterChip(run == i, { run = i; fit++ }, { Text(stringResource(R.string.run_n, i + 1)) }) }
                }
                if (cur != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StateChip(cur.state)
                        Text("${Fmt.speed(cur.speedMps, s)} ${Fmt.speedUnit(s)}", style = MaterialTheme.typography.headlineMedium)
                    }
                    Text("${Fmt.time(cur.timeMs)} · ${Fmt.alt(cur.altM, s)} · ${"%.1f".format(cur.gForce)} G", style = MaterialTheme.typography.titleMedium)
                } else Text(stringResource(R.string.map_hint), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(value = idx.coerceAtLeast(0).toFloat(), onValueChange = { idx = it.toInt() }, valueRange = 0f..(shown.size - 1).coerceAtLeast(1).toFloat(),
                    modifier = Modifier.heightIn(min = 48.dp))
            }
        }
    }
}
