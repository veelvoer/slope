package be.veelvoer.slope.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.R

/** Explains every permission BEFORE asking. Only location + notifications are used; nothing else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onDone: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    val fine = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { step = 1 }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 2 }
    val bg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 3 }
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.permissions)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) }) { pad ->
        Column(Modifier.padding(pad).padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.privacy_promise), style = MaterialTheme.typography.titleLarge)
            when (step) {
                0 -> Ask(Icons.Filled.MyLocation, R.string.perm_loc_title, R.string.perm_loc_body, R.string.continue_label) {
                    fine.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
                1 -> Ask(Icons.Filled.Notifications, R.string.perm_notif_title, R.string.perm_notif_body, R.string.continue_label) {
                    if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else step = 2 }
                3 -> Ask(Icons.Filled.BatteryChargingFull, R.string.perm_batt_title, R.string.perm_batt_body, R.string.continue_label) {
                    val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager
                    if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) runCatching {
                        ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            android.net.Uri.parse("package:" + ctx.packageName)))
                    }
                    onDone() }
                else -> Ask(Icons.Filled.LocationOn, R.string.perm_bg_title, R.string.perm_bg_body, R.string.continue_label) {
                    if (Build.VERSION.SDK_INT >= 29 && hasLocation(ctx)) bg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else onDone() }
            }
            if (step >= 2) TextButton(onClick = onDone) { Text(stringResource(R.string.skip)) }
        }
    }
}

@Composable
private fun Ask(icon: ImageVector, title: Int, body: Int, cta: Int, onClick: () -> Unit) {
    Card(shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(56.dp))
            Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) { Text(stringResource(cta), style = MaterialTheme.typography.titleMedium) }
        }
    }
}
