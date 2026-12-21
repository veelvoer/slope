package be.veelvoer.slope.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class NeedsPermission(val info: UpdateInfo) : UpdateState
    data class Installing(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}

/**
 * Obtainium-style self updater: check GitHub Releases -> download the APK with progress -> verify SHA-256
 * (when GitHub provides it) -> install through the system PackageInstaller. Works across releases because
 * all CI builds are signed with the same release key.
 */
@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val ctx: Context, private val updater: Updater, private val settings: SettingsRepo,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    fun dismiss() { if (_state.value is UpdateState.Available || _state.value is UpdateState.UpToDate || _state.value is UpdateState.Failed) _state.value = UpdateState.Idle }

    /** Automatic checks (manual = false) run at most once a day and only if enabled. */
    fun check(manual: Boolean, current: String, s: Settings) {
        if (job?.isActive == true) return
        if (!manual && (!s.updateCheck || System.currentTimeMillis() - s.lastUpdateCheck < 86_400_000L)) return
        job = scope.launch {
            _state.value = UpdateState.Checking
            runCatching { updater.check(current) }
                .onSuccess { info ->
                    settings.update { it.copy(lastUpdateCheck = System.currentTimeMillis()) }
                    _state.value = if (info != null) UpdateState.Available(info) else if (manual) UpdateState.UpToDate else UpdateState.Idle
                }
                .onFailure { _state.value = if (manual) UpdateState.Failed(it.message ?: "Update check failed") else UpdateState.Idle }
        }
    }

    fun canInstall() = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Download + install. If the "install unknown apps" permission is missing, opens its settings page first. */
    fun install(info: UpdateInfo) {
        if (job?.isActive == true) return
        val url = info.apkUrl ?: run { _state.value = UpdateState.Failed("No APK attached to this release", info); return }
        if (!canInstall()) {
            _state.value = UpdateState.NeedsPermission(info)
            ctx.startActivity(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        job = scope.launch {
            try {
                _state.value = UpdateState.Downloading(info, 0f)
                val file = withContext(Dispatchers.IO) { download(url, info) { p -> _state.value = UpdateState.Downloading(info, p) } }
                _state.value = UpdateState.Installing(info)
                withContext(Dispatchers.IO) { commit(file) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { _state.value = UpdateState.Failed(e.message ?: "Update failed", info) }
        }
    }

    fun cancel() { job?.cancel(); _state.value = UpdateState.Idle }

    private fun download(url: String, info: UpdateInfo, onProgress: (Float) -> Unit): File {
        val dir = File(ctx.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
        val out = File(dir, "slope-${info.version}.apk")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "slope-update-check")
            if (c.responseCode != 200) error("Download failed (HTTP ${c.responseCode})")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L; var last = 0f
            c.inputStream.use { ins -> out.outputStream().use { os ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf); if (n < 0) break
                    os.write(buf, 0, n); md.update(buf, 0, n); done += n
                    if (total > 0) { val p = (done.toFloat() / total).coerceIn(0f, 1f); if (p - last >= 0.01f) { last = p; onProgress(p) } }
                }
            } }
            info.sha256?.let { exp ->
                val got = md.digest().joinToString("") { "%02x".format(it) }
                if (!got.equals(exp, ignoreCase = true)) { out.delete(); error("Checksum mismatch — download corrupted") }
            }
        } finally { c.disconnect() }
        return out
    }

    private fun commit(apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { session ->
            apk.inputStream().use { ins -> session.openWrite("slope.apk", 0, apk.length()).use { os -> ins.copyTo(os); session.fsync(os) } }
            val intent = Intent(ctx, InstallResultReceiver::class.java).setAction(ACTION)
            val pending = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
    }

    internal fun onInstallResult(status: Int, message: String?) {
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> _state.value = UpdateState.Idle // process is replaced by the new version
            else -> {
                val info = (_state.value as? UpdateState.Installing)?.info
                _state.value = UpdateState.Failed(
                    if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
                        "Signature differs from the installed app. Uninstall once, then install this version (later updates will work)."
                    else message ?: "Install failed ($status)", info)
            }
        }
    }

    companion object { const val ACTION = "be.veelvoer.slope.INSTALL_RESULT" }
}

/** Receives the PackageInstaller result; launches the system confirmation if Android needs one. */
@dagger.hilt.android.AndroidEntryPoint
class InstallResultReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: UpdateManager
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
        } else manager.onInstallResult(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
