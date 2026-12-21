package be.veelvoer.slope.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.semantics
import be.veelvoer.slope.R
import be.veelvoer.slope.data.ThemeMode
import be.veelvoer.slope.ui.AppViewModel
import be.veelvoer.slope.ui.components.SectionTitle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()
    val snack = remember { SnackbarHostState() }
    val msg by vm.message.collectAsState()
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message.value = null } }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(vm::exportAll) }
    Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) },
        contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { SectionTitle(stringResource(R.string.appearance)) }
            item {
                Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
                val themeLabels = ThemeMode.entries.map { stringResource(when (it) { ThemeMode.SYSTEM -> R.string.theme_system; ThemeMode.LIGHT -> R.string.theme_light; ThemeMode.DARK -> R.string.theme_dark }) }
                ButtonGroup(overflowIndicator = {}, modifier = Modifier.padding(vertical = 8.dp)) {
                    ThemeMode.entries.forEachIndexed { k, m ->
                        toggleableItem(s.theme == m, themeLabels[k],
                            { vm.update { it.copy(theme = m) } }, weight = 1f)
                    }
                }
            }
            item { Toggle(R.string.dynamic_color, R.string.dynamic_color_desc, s.dynamicColor && Build.VERSION.SDK_INT >= 31, Build.VERSION.SDK_INT >= 31) { v -> vm.update { it.copy(dynamicColor = v) } } }
            item { Toggle(R.string.amoled, R.string.amoled_desc, s.amoled) { v -> vm.update { it.copy(amoled = v) } } }
            item { Toggle(R.string.reduce_motion, R.string.reduce_motion_desc, s.reduceMotion) { v -> vm.update { it.copy(reduceMotion = v) } } }
            item { Toggle(R.string.map_tiles, R.string.map_tiles_desc, s.tiles) { v -> vm.update { it.copy(tiles = v) } } }
            item { SectionTitle(stringResource(R.string.units)) }
            item {
                val lMetric = stringResource(R.string.metric); val lImp = stringResource(R.string.imperial)
                ButtonGroup(overflowIndicator = {}) {
                    toggleableItem(!s.imperial, lMetric, { vm.update { it.copy(imperial = false) } }, weight = 1f)
                    toggleableItem(s.imperial, lImp, { vm.update { it.copy(imperial = true) } }, weight = 1f)
                }
            }
            item { SectionTitle(stringResource(R.string.recording)) }
            item { Toggle(R.string.voice, R.string.voice_desc, s.voice) { v -> vm.update { it.copy(voice = v) } } }
            item { Toggle(R.string.low_power, R.string.low_power_desc, s.lowPower) { v -> vm.update { it.copy(lowPower = v) } } }
            item {
                Text(stringResource(R.string.max_hours, s.maxRecordHours), style = MaterialTheme.typography.titleMedium)
                Slider(s.maxRecordHours.toFloat(), { v -> vm.update { it.copy(maxRecordHours = v.toInt()) } }, valueRange = 2f..24f, steps = 21)
                Text(stringResource(R.string.weight, s.weightKg.toInt()), style = MaterialTheme.typography.titleMedium)
                Slider(s.weightKg, { v -> vm.update { it.copy(weightKg = v.toInt().toFloat()) } }, valueRange = 40f..140f)
            }
            item { Toggle(R.string.debug_view, R.string.debug_view_desc, s.debug) { v -> vm.update { it.copy(debug = v) } } }
            item { SectionTitle(stringResource(R.string.data)) }
            item { Text(stringResource(R.string.data_local), style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton({ exporter.launch("slope-backup.json") }, Modifier.padding(top = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.export_all)) } }
            item { SectionTitle(stringResource(R.string.updates)) }
            item { Toggle(R.string.update_check, R.string.update_check_desc, s.updateCheck) { v -> vm.update { it.copy(updateCheck = v) } } }
            item {
                val us by vm.updateState.collectAsState()
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.current_version, be.veelvoer.slope.BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                    be.veelvoer.slope.ui.components.UpdateCard(us, vm::installUpdate, vm::cancelUpdate, vm::dismissUpdate)
                    FilledTonalButton({ vm.checkUpdate(true) }, enabled = us is be.veelvoer.slope.data.UpdateState.Idle || us is be.veelvoer.slope.data.UpdateState.UpToDate || us is be.veelvoer.slope.data.UpdateState.Failed,
                        modifier = Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.check_now)) }
                }
            }
            item { SectionTitle(stringResource(R.string.about)) }
            item { Text(stringResource(R.string.about_text, be.veelvoer.slope.BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun Toggle(title: Int, desc: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, enabled, Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { Text(stringResource(title), style = MaterialTheme.typography.titleMedium); Text(stringResource(desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Switch(checked, null, enabled = enabled)
    }
}
