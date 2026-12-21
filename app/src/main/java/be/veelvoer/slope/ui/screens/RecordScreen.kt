package be.veelvoer.slope.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.draw.clip
import be.veelvoer.slope.ui.LiveMap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.R
import be.veelvoer.slope.service.RecordingService
import be.veelvoer.slope.ui.AppViewModel
import be.veelvoer.slope.ui.components.*
import be.veelvoer.slope.ui.theme.HugeSpeed
import be.veelvoer.slope.ui.theme.StateColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecordScreen(vm: AppViewModel, onStopped: (Long) -> Unit, onBack: () -> Unit) {
    val live by vm.live.collectAsState()
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    var wasRecording by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var lastId by remember { mutableLongStateOf(0L) }
    var bigMap by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    if (live.recording) { wasRecording = true; lastId = live.sessionId }
    // when recording ends (stop pressed, demo finished, guard) -> show the day
    LaunchedEffect(live.recording) { if (wasRecording && !live.recording && lastId != 0L) onStopped(lastId) }
    // if nothing is recording shortly after opening, go back
    LaunchedEffect(Unit) { delay(8000); if (!vm.live.value.recording && !wasRecording) onBack() }
    BackHandler { onBack() } // predictive back: recording continues in the background

    val bg = StateColors.of(live.state).copy(alpha = 0.16f)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().background(bg).safeDrawingPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                StateChip(live.state)
                if (!live.gpsOk) Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(40.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.gps_searching), style = MaterialTheme.typography.titleMedium)
                }
            }
            if (live.lat != 0.0) Box(Modifier.fillMaxWidth().height(if (bigMap) 360.dp else 150.dp).clip(MaterialTheme.shapes.extraLarge)) {
                LiveMap(live.trail, live.lat, live.lon, isSystemInDarkTheme(), s.tiles, Modifier.fillMaxSize(), interactive = bigMap, follow = follow, zoom = if (bigMap) 16.0 else 15.5)
                Column(Modifier.align(Alignment.TopEnd).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalIconButton({ bigMap = !bigMap }, Modifier.size(52.dp)) { Icon(if (bigMap) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull, stringResource(R.string.toggle_map_size)) }
                    if (bigMap) FilledTonalIconToggleButton(follow, { follow = it }, Modifier.size(52.dp)) { Icon(Icons.Filled.MyLocation, stringResource(R.string.follow_me)) }
                }
            }
            val speed = Fmt.speed(live.speedMps, s)
            Text(speed, style = HugeSpeed, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 1,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "$speed ${Fmt.speedUnit(s)}" })
            Text(Fmt.speedUnit(s), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.top_speed), Fmt.speed(live.topSpeedMps, s), Modifier.weight(1f), Fmt.speedUnit(s), MaterialTheme.colorScheme.secondary)
                StatTile(stringResource(R.string.runs), live.runs.toString(), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.vertical), Fmt.vert(live.descentM, s), Modifier.weight(1f))
                StatTile(stringResource(R.string.altitude), Fmt.alt(live.altM, s), Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatTile(stringResource(R.string.distance), Fmt.dist(live.distanceM, s), Modifier.weight(1f))
                StatTile(stringResource(R.string.duration), Fmt.dur(live.nowMs - live.startMs), Modifier.weight(1f))
            }
            if (live.battery in 0..20) Text(stringResource(R.string.battery_hint, live.battery), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
            if (s.debug) DebugPanel(live)
        }
        // pinned controls: always reachable, never scrolled away
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!live.demo) {
                val pauseLabel = stringResource(if (live.paused) R.string.resume else R.string.pause)
                ButtonGroup(overflowIndicator = {}) {
                    toggleableItem(checked = live.paused, label = pauseLabel,
                        onCheckedChange = { RecordingService.pause(ctx, !live.paused) }, icon = { Icon(if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null) },
                        weight = 1f)
                }
            }
            HoldButton(stringResource(R.string.stop), stringResource(R.string.hold_to_stop), onDone = {
                if (live.demo) vm.stopDemo() else RecordingService.stop(ctx) }, Modifier.fillMaxWidth())
        }
        }
    }
}

@Composable
fun DebugPanel(l: be.veelvoer.slope.service.Live) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Column(Modifier.padding(16.dp).fillMaxWidth()) {
            Text("DEBUG", style = MaterialTheme.typography.labelLarge)
            Text("state=${l.state}  raw=${l.rawState}  confidence=${"%.2f".format(l.confidence)}", style = MaterialTheme.typography.bodyMedium)
            Text("speed raw=${"%.1f".format(l.rawSpeedMps * 3.6f)} filtered=${"%.1f".format(l.speedMps * 3.6f)} km/h  gps±${"%.0f".format(l.gpsAccuracyM)} m", style = MaterialTheme.typography.bodyMedium)
            Text("vz=${"%.2f".format(l.verticalSpeed)} m/s  vib=${"%.2f".format(l.vibration)}  gps=${l.gpsOk}  pts=${l.points}", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { l.confidence }, Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}
