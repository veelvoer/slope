package be.veelvoer.slope.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import be.veelvoer.slope.Fmt
import be.veelvoer.slope.R
import be.veelvoer.slope.domain.stats.LifetimeCalc
import be.veelvoer.slope.ui.AppViewModel
import be.veelvoer.slope.ui.ShareCard
import be.veelvoer.slope.ui.components.SectionTitle
import be.veelvoer.slope.ui.components.StatTile
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Tiny summary a friend can send; compared locally (no server). */
@Serializable
data class FriendCard(val name: String, val days: Int, val runs: Int, val descentM: Double, val distanceM: Double, val topSpeedMps: Float, val longestRunM: Double)

val AVATARS = listOf("🏂", "⛷️", "🏔️", "❄️", "🦊", "🐻", "🦅", "🔥")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProfileScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsState()
    val all by vm.sessions.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val inSeason = all.filter { s.season == 0 || Fmt.season(it.startMs) == s.season }
    val lt = remember(inSeason) { LifetimeCalc.compute(inSeason) }
    var friend by remember { mutableStateOf<FriendCard?>(null) }
    val me = FriendCard(s.name.ifBlank { stringResource(R.string.me) }, lt.days, lt.runs, lt.descentM, lt.distanceM, lt.topSpeedMps, lt.longestRunM)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { runCatching { ctx.contentResolver.openInputStream(it)!!.bufferedReader().readText() }
            .onSuccess { t -> runCatching { friend = Json { ignoreUnknownKeys = true }.decodeFromString(FriendCard.serializer(), t) } } } }
    val seasons = all.map { Fmt.season(it.startMs) }.distinct().sortedDescending()

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.profile)) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } }) },
        contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text(AVATARS[s.avatar % AVATARS.size], style = MaterialTheme.typography.displayMedium) } }
                    OutlinedTextField(s.name, { n -> vm.update { it.copy(name = n) } }, label = { Text(stringResource(R.string.your_name)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AVATARS.forEachIndexed { i, a -> FilterChip(s.avatar == i, { vm.update { it.copy(avatar = i) } }, { Text(a) }) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(s.season == 0, { vm.update { it.copy(season = 0) } }, { Text(stringResource(R.string.all_time)) })
                    seasons.forEach { y -> FilterChip(s.season == y, { vm.update { it.copy(season = y) } }, { Text("$y/${(y + 1) % 100}") }) }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(stringResource(R.string.days), lt.days.toString(), Modifier.weight(1f)); StatTile(stringResource(R.string.runs), lt.runs.toString(), Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(stringResource(R.string.total_vertical), Fmt.vert(lt.descentM, s), Modifier.weight(1f)); StatTile(stringResource(R.string.distance), Fmt.dist(lt.distanceM, s), Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(stringResource(R.string.top_speed), Fmt.speed(lt.topSpeedMps, s), Modifier.weight(1f), Fmt.speedUnit(s), MaterialTheme.colorScheme.secondary)
                        StatTile(stringResource(R.string.longest_run), Fmt.dist(lt.longestRunM, s), Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(stringResource(R.string.streak_best), "${lt.longestStreak}", Modifier.weight(1f), stringResource(R.string.days).lowercase())
                        StatTile(stringResource(R.string.streak_now), "${lt.currentStreak}", Modifier.weight(1f), stringResource(R.string.days).lowercase()) }
                }
            }
            item { SectionTitle(stringResource(R.string.records)) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    lt.topSession?.let { Text(stringResource(R.string.record_top, Fmt.speed(lt.topSpeedMps, s), Fmt.speedUnit(s), Fmt.date(it.startMs), it.resort.ifBlank { "—" }), style = MaterialTheme.typography.bodyLarge) }
                    lt.bestDay?.let { Text(stringResource(R.string.record_best_day, Fmt.vert(it.descentM, s), Fmt.date(it.startMs)), style = MaterialTheme.typography.bodyLarge) }
                    Text(stringResource(R.string.record_alt, Fmt.alt(lt.maxAltM, s)), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.record_air, lt.jumps, lt.airMs / 1000.0), style = MaterialTheme.typography.bodyLarge)
                }
            }
            item { SectionTitle(stringResource(R.string.achievements)) }
            items(lt.achievements.size) { i ->
                val a = lt.achievements[i]
                Card(colors = CardDefaults.cardColors(containerColor = if (a.unlocked) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh), shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp).fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (a.unlocked) Icons.Filled.EmojiEvents else Icons.Filled.Lock, null)
                            Text(stringResource(a.title), style = MaterialTheme.typography.titleMedium)
                        }
                        LinearWavyProgressIndicator(progress = { a.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.per_resort)) }
            val maxR = lt.resorts.maxOfOrNull { it.second } ?: 1.0
            items(lt.resorts.size) { i ->
                val (n, v) = lt.resorts[i]
                Column { Text("$n · ${Fmt.vert(v, s)}", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { (v / maxR).toFloat() }, Modifier.fillMaxWidth().height(12.dp).clip(CircleShape)) }
            }
            item { SectionTitle(stringResource(R.string.friends)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton({ ShareCard.shareText(ctx, "slope-profile.json", "application/json", Json.encodeToString(FriendCard.serializer(), me)) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.share_my_stats)) }
                    OutlinedButton({ picker.launch(arrayOf("application/json", "*/*")) }, Modifier.heightIn(min = 56.dp)) { Text(stringResource(R.string.compare_friend)) }
                }
            }
            friend?.let { f -> item { Compare(me, f, s) } }
        }
    }
}

@Composable
private fun Compare(a: FriendCard, b: FriendCard, s: be.veelvoer.slope.data.Settings) {
    Card(shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row { Text("", Modifier.weight(1.2f)); Text(a.name, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium); Text(b.name, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium) }
            fun row(l: Int, x: String, y: String, xWins: Boolean?) = @Composable {
                Row { Text(stringResource(l), Modifier.weight(1.2f)); 
                    Text(x, Modifier.weight(1f), textAlign = TextAlign.End, style = if (xWins == true) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = if (xWins == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(y, Modifier.weight(1f), textAlign = TextAlign.End, style = if (xWins == false) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = if (xWins == false) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) }
            }
            row(R.string.days, "${a.days}", "${b.days}", a.days > b.days).invoke()
            row(R.string.runs, "${a.runs}", "${b.runs}", a.runs > b.runs).invoke()
            row(R.string.total_vertical, Fmt.vert(a.descentM, s), Fmt.vert(b.descentM, s), a.descentM > b.descentM).invoke()
            row(R.string.distance, Fmt.dist(a.distanceM, s), Fmt.dist(b.distanceM, s), a.distanceM > b.distanceM).invoke()
            row(R.string.top_speed, Fmt.speed(a.topSpeedMps, s), Fmt.speed(b.topSpeedMps, s), a.topSpeedMps > b.topSpeedMps).invoke()
        }
    }
}
