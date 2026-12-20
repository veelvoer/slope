package be.veelvoer.slope.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.R
import be.veelvoer.slope.data.SessionEntity
import be.veelvoer.slope.data.Settings
import be.veelvoer.slope.service.RecordingService
import be.veelvoer.slope.ui.AppViewModel
import be.veelvoer.slope.ui.components.SectionTitle
import be.veelvoer.slope.ui.theme.LocalReduceMotion

fun hasLocation(ctx: android.content.Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(vm: AppViewModel, onOpenDay: (Long) -> Unit, onRecord: () -> Unit, onProfile: () -> Unit, onSettings: () -> Unit, onPermissions: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val live by vm.live.collectAsState()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val msg by vm.message.collectAsState()
    val imported = stringResource(R.string.imported)
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.importFile(it) { n -> vm.message.value = imported.format(n) } } }
    val upd by vm.update.collectAsState()
    LaunchedEffect(Unit) { vm.checkUpdate() }
    LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    var menu by remember { mutableStateOf(false) }
    val seasons = remember(sessions) { sessions.map { Fmt.season(it.startMs) }.distinct().sortedDescending() }
    val shown = sessions.filter { !it.active && (settings.season == 0 || Fmt.season(it.startMs) == settings.season) }

    fun start() {
        if (!hasLocation(ctx)) { onPermissions(); return }
        RecordingService.start(ctx); onRecord()
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            HorizontalFloatingToolbar(expanded = true, floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = { if (live.recording) onRecord() else start() }) {
                    Icon(if (live.recording) Icons.Filled.Speed else Icons.Filled.PlayArrow, stringResource(if (live.recording) R.string.open_recording else R.string.start_recording))
                }
            }) {
                IconButton(onClick = onProfile) { Icon(Icons.Filled.Person, stringResource(R.string.profile)) }
                IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) { Icon(Icons.Filled.FileOpen, stringResource(R.string.import_data)) }
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.Science, stringResource(R.string.demo_mode)) }
                IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
            }
        }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 24.dp))
                Text(if (settings.name.isBlank()) stringResource(R.string.tagline) else stringResource(R.string.hello, settings.name),
                    style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            upd?.let { u -> item { UpdateBanner(u.version, onGet = { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.apkUrl ?: u.pageUrl))) },
                onNotes = { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u.pageUrl))) }, onDismiss = { vm.update.value = null }) } }
            if (live.recording) item { RecordingBanner(live.speedMps, settings, live.demo, onRecord) }
            if (seasons.size > 1) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(settings.season == 0, { vm.update { it.copy(season = 0) } }, { Text(stringResource(R.string.all_time)) })
                    seasons.forEach { y -> FilterChip(settings.season == y, { vm.update { it.copy(season = y) } }, { Text("$y/${(y + 1) % 100}") }) }
                }
            }
            if (shown.isEmpty()) item { EmptyState(onDemo = { vm.startDemo { onOpenDay(it) }; onRecord() }) }
            items(shown, key = { it.id }) { DayCard(it, settings) { onOpenDay(it.id) } }
        }
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, title = { Text(stringResource(R.string.demo_mode)) },
        text = { Text(stringResource(R.string.demo_explain)) },
        confirmButton = { TextButton(onClick = { menu = false; vm.startDemo { onOpenDay(it) }; onRecord() }) { Text(stringResource(R.string.start)) } },
        dismissButton = { TextButton(onClick = { menu = false }) { Text(stringResource(R.string.cancel)) } })
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecordingBanner(speed: Float, s: Settings, demo: Boolean, onClick: () -> Unit) {
    Card(onClick = onClick, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(20.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LoadingIndicator(Modifier.size(56.dp))
            Column {
                Text(stringResource(if (demo) R.string.demo_running else R.string.recording_now), style = MaterialTheme.typography.titleLarge)
                Text("${Fmt.speed(speed, s)} ${Fmt.speedUnit(s)}", style = MaterialTheme.typography.headlineMedium)
            }
        }
    }
}

@Composable
private fun EmptyState(onDemo: () -> Unit) {
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(28.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Snowboarding, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.empty_body), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick = onDemo, modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.try_demo)) }
        }
    }
}

@Composable
private fun DayCard(s: SessionEntity, st: Settings, onClick: () -> Unit) {
    Card(onClick = onClick, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(20.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.name.ifBlank { Fmt.date(s.startMs) }, style = MaterialTheme.typography.titleLarge)
                    Text(listOfNotNull(if (s.name.isNotBlank()) Fmt.date(s.startMs) else null, s.resort.ifBlank { null }, if (s.demo) stringResource(R.string.demo_tag) else null)
                        .joinToString(" · ").ifBlank { Fmt.time(s.startMs) }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${Fmt.speed(s.topSpeedMps, st)}", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.secondary)
                Text(" ${Fmt.speedUnit(st)}", style = MaterialTheme.typography.labelLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({}, { Text(stringResource(R.string.n_runs, s.runs)) })
                AssistChip({}, { Text("↓ " + Fmt.vert(s.descentM, st)) })
                AssistChip({}, { Text(Fmt.dist(s.distanceM, st)) })
            }
        }
    }
}

@Composable
private fun UpdateBanner(version: String, onGet: () -> Unit, onNotes: () -> Unit, onDismiss: () -> Unit) {
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_available, version), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onGet, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.update_download)) }
                TextButton(onNotes) { Text(stringResource(R.string.update_notes)) }
                TextButton(onDismiss) { Text(stringResource(R.string.later)) }
            }
        }
    }
}
