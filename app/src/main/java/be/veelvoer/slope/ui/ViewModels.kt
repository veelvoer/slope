package be.veelvoer.slope.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import be.veelvoer.slope.data.*
import be.veelvoer.slope.domain.ActivityState
import be.veelvoer.slope.service.DemoPlayer
import be.veelvoer.slope.service.RecorderEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    private val repo: Repo, private val settingsRepo: SettingsRepo, private val engine: RecorderEngine,
    private val updater: Updater, private val demo: DemoPlayer, private val exchange: Exchange, @ApplicationContext private val ctx: Context,
) : ViewModel() {
    val settings = settingsRepo.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val sessions = repo.sessions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val live = engine.live
    val message = MutableStateFlow<String?>(null)
    val update = MutableStateFlow<UpdateInfo?>(null)
    val checking = MutableStateFlow(false)

    /** Automatic check: at most once a day, only if enabled. Manual check ignores both. */
    fun checkUpdate(manual: Boolean = false, upToDate: String = "") = viewModelScope.launch {
        val s = settings.value
        if (!manual && (!s.updateCheck || System.currentTimeMillis() - s.lastUpdateCheck < 86_400_000L)) return@launch
        checking.value = true
        runCatching { updater.check(be.veelvoer.slope.BuildConfig.VERSION_NAME) }
            .onSuccess { update.value = it; settingsRepo.update { st -> st.copy(lastUpdateCheck = System.currentTimeMillis()) }
                if (manual && it == null) message.value = upToDate }
            .onFailure { if (manual) message.value = it.message ?: "Update check failed" }
        checking.value = false
    }

    fun update(f: (Settings) -> Settings) = viewModelScope.launch { settingsRepo.update(f) }
    fun startDemo(onDone: (Long) -> Unit) = demo.start(viewModelScope, onDone = onDone)
    fun stopDemo() { demo.cancel(); viewModelScope.launch { if (engine.live.value.recording) engine.end(System.currentTimeMillis()) } }
    fun delete(id: Long) = viewModelScope.launch { repo.deleteSession(id) }
    suspend fun hasActive() = repo.activeSession() != null

    fun importFile(uri: Uri, ok: (Int) -> Unit) = viewModelScope.launch {
        val n = runCatching {
            withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() } }
                .let { exchange.importJson(it) }
        }.getOrElse { message.value = it.message ?: "Import failed"; -1 }
        if (n >= 0) ok(n)
    }
    fun exportAll(uri: Uri) = viewModelScope.launch {
        val text = exchange.exportJson(profileName = settings.value.name)
        withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(text) } }
        message.value = "OK"
    }
    suspend fun profileCard(): String = exchange.exportJson(emptyList())
}

@HiltViewModel
class DayViewModel @Inject constructor(
    handle: SavedStateHandle, private val repo: Repo, private val exchange: Exchange, @ApplicationContext private val ctx: Context,
) : ViewModel() {
    val id: Long = handle["id"] ?: 0
    private val _day = MutableStateFlow<Day?>(null)
    val day = _day.asStateFlow()
    init { reload() }
    fun reload() { viewModelScope.launch { _day.value = repo.load(id) } }
    fun relabel(startMs: Long, endMs: Long, s: ActivityState) = viewModelScope.launch { repo.relabel(id, startMs, endMs, s); reload() }
    fun resetManual() = viewModelScope.launch { repo.clearManual(id); reload() }
    fun meta(name: String, resort: String, weather: String) = viewModelScope.launch { repo.updateMeta(id, name, resort, weather); reload() }
    fun rename(startMs: Long, name: String) = viewModelScope.launch { repo.renameRun(id, startMs, name); reload() }
    fun delete(done: () -> Unit) = viewModelScope.launch { repo.deleteSession(id); done() }
    suspend fun gpx() = exchange.exportGpx(id)
    suspend fun json() = exchange.exportJson(listOf(id))
}
