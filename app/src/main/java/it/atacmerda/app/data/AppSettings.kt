package it.atacmerda.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Chiaro"),
    DARK("Scuro"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoUpdateCheck: Boolean = true,
    val useRealData: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val lastUpdateResult: String = "",
    val availableUpdate: UpdateInfo? = null,
    val lastNotifiedVersion: String = "",
)

class SettingsRepository(private val context: Context) {
    private val themeKey = stringPreferencesKey("theme_mode")
    private val autoUpdateKey = booleanPreferencesKey("auto_update_check")
    private val realDataKey = booleanPreferencesKey("use_real_data")
    private val lastCheckKey = longPreferencesKey("last_update_check_ms")
    private val lastResultKey = stringPreferencesKey("last_update_result")
    private val availableUpdateKey = stringPreferencesKey("available_update_json")
    private val notifiedVersionKey = stringPreferencesKey("last_notified_version")

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }
        .map { prefs ->
            AppSettings(
                themeMode = runCatching { ThemeMode.valueOf(prefs[themeKey] ?: ThemeMode.SYSTEM.name) }.getOrDefault(ThemeMode.SYSTEM),
                autoUpdateCheck = prefs[autoUpdateKey] ?: true,
                useRealData = prefs[realDataKey] ?: true,
                lastUpdateCheckMs = prefs[lastCheckKey] ?: 0L,
                lastUpdateResult = prefs[lastResultKey] ?: "",
                availableUpdate = prefs[availableUpdateKey]?.let { UpdateInfo.fromJson(it) },
                lastNotifiedVersion = prefs[notifiedVersionKey] ?: "",
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[themeKey] = mode.name }
    }

    suspend fun setAutoUpdateCheck(enabled: Boolean) {
        context.settingsDataStore.edit { it[autoUpdateKey] = enabled }
    }

    suspend fun setUseRealData(enabled: Boolean) {
        context.settingsDataStore.edit { it[realDataKey] = enabled }
    }

    suspend fun recordUpdateCheck(checkedAtMs: Long, result: String, update: UpdateInfo?) {
        context.settingsDataStore.edit { prefs ->
            prefs[lastCheckKey] = checkedAtMs
            prefs[lastResultKey] = result
            if (update != null) prefs[availableUpdateKey] = update.toJson() else prefs.remove(availableUpdateKey)
        }
    }

    suspend fun clearAvailableUpdate() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(availableUpdateKey)
            prefs.remove(lastResultKey)
        }
    }

    suspend fun setLastNotifiedVersion(version: String) {
        context.settingsDataStore.edit { it[notifiedVersionKey] = version }
    }
}
