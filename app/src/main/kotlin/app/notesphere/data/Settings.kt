package app.notesphere.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import app.notesphere.core.model.BackgroundType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ds by preferencesDataStore("notesphere_prefs")

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class DoubleTapAction { CREATE_NOTE, ZOOM }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val defaultBackground: BackgroundType = BackgroundType.DOTS,
    val showMinimap: Boolean = true,
    val haptics: Boolean = true,
    val doubleTap: DoubleTapAction = DoubleTapAction.CREATE_NOTE,
    val onboardingDone: Boolean = false,
    val lastWorkspaceId: String? = null,
    val recentSearches: List<String> = emptyList(),
)

/** Preferences only (DataStore); workspaces themselves are JSON files. */
class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme"); val bg = stringPreferencesKey("bg"); val mini = booleanPreferencesKey("mini")
        val haptics = booleanPreferencesKey("haptics"); val dtap = stringPreferencesKey("dtap"); val onboarding = booleanPreferencesKey("onboarding")
        val last = stringPreferencesKey("last"); val recent = stringPreferencesKey("recent")
    }
    private fun <E : Enum<E>> parse(s: String?, f: (String) -> E, d: E) = s?.let { runCatching { f(it) }.getOrNull() } ?: d
    private fun read(p: Preferences) = AppSettings(
        parse(p[K.theme], ThemeMode::valueOf, ThemeMode.SYSTEM), parse(p[K.bg], BackgroundType::valueOf, BackgroundType.DOTS), p[K.mini] ?: true, p[K.haptics] ?: true,
        parse(p[K.dtap], DoubleTapAction::valueOf, DoubleTapAction.CREATE_NOTE), p[K.onboarding] ?: false, p[K.last], p[K.recent]?.split('\u001F')?.filter { it.isNotBlank() } ?: emptyList())
    val flow: Flow<AppSettings> = context.ds.data.map(::read)
    suspend fun update(f: (AppSettings) -> AppSettings) = context.ds.edit { p ->
        val n = f(read(p))
        p[K.theme] = n.theme.name; p[K.bg] = n.defaultBackground.name; p[K.mini] = n.showMinimap; p[K.haptics] = n.haptics; p[K.dtap] = n.doubleTap.name; p[K.onboarding] = n.onboardingDone
        if (n.lastWorkspaceId != null) p[K.last] = n.lastWorkspaceId else p.remove(K.last)
        p[K.recent] = n.recentSearches.take(8).joinToString("\u001F")
    }
}
