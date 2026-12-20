package be.veelvoer.slope.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.store by preferencesDataStore("slope_settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val name: String = "", val avatar: Int = 0,
    val imperial: Boolean = false, // mph + feet
    val theme: ThemeMode = ThemeMode.SYSTEM, val amoled: Boolean = false,
    val dynamicColor: Boolean = true, val reduceMotion: Boolean = false,
    val voice: Boolean = false, val lowPower: Boolean = false,
    val debug: Boolean = false, val onboarded: Boolean = false,
    val weightKg: Float = 75f, val maxRecordHours: Int = 14,
    val tiles: Boolean = true,
    val updateCheck: Boolean = true, val lastUpdateCheck: Long = 0,
    val season: Int = 0, // 0 = all time, else the season start year (Aug..Jul)
)

@Singleton
class SettingsRepo @Inject constructor(@ApplicationContext private val ctx: Context) {
    private object K {
        val name = stringPreferencesKey("name"); val avatar = intPreferencesKey("avatar")
        val imperial = booleanPreferencesKey("imperial"); val theme = intPreferencesKey("theme")
        val amoled = booleanPreferencesKey("amoled"); val dyn = booleanPreferencesKey("dyn")
        val reduce = booleanPreferencesKey("reduce"); val voice = booleanPreferencesKey("voice")
        val low = booleanPreferencesKey("low"); val debug = booleanPreferencesKey("debug")
        val onboarded = booleanPreferencesKey("onboarded"); val weight = floatPreferencesKey("weight")
        val maxH = intPreferencesKey("maxh"); val tiles = booleanPreferencesKey("tiles"); val upd = booleanPreferencesKey("upd"); val lastUpd = longPreferencesKey("lastupd"); val season = intPreferencesKey("season")
    }
    private fun read(p: Preferences) = Settings(p[K.name] ?: "", p[K.avatar] ?: 0, p[K.imperial] ?: false,
        ThemeMode.entries[p[K.theme] ?: 0], p[K.amoled] ?: false, p[K.dyn] ?: true, p[K.reduce] ?: false,
        p[K.voice] ?: false, p[K.low] ?: false, p[K.debug] ?: false, p[K.onboarded] ?: false,
        p[K.weight] ?: 75f, p[K.maxH] ?: 14, p[K.tiles] ?: true, p[K.upd] ?: true, p[K.lastUpd] ?: 0L, p[K.season] ?: 0)
    val flow: Flow<Settings> = ctx.store.data.map(::read)
    suspend fun update(f: (Settings) -> Settings) {
        ctx.store.edit { p ->
            val n = f(read(p))
            p[K.name] = n.name; p[K.avatar] = n.avatar; p[K.imperial] = n.imperial; p[K.theme] = n.theme.ordinal
            p[K.amoled] = n.amoled; p[K.dyn] = n.dynamicColor; p[K.reduce] = n.reduceMotion; p[K.voice] = n.voice
            p[K.low] = n.lowPower; p[K.debug] = n.debug; p[K.onboarded] = n.onboarded; p[K.weight] = n.weightKg
            p[K.maxH] = n.maxRecordHours; p[K.tiles] = n.tiles; p[K.upd] = n.updateCheck; p[K.lastUpd] = n.lastUpdateCheck; p[K.season] = n.season
        }
    }
}
