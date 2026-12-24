package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserPreferences(
    val displayName: String = "You",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val callTonesEnabled: Boolean = true,
)

class PreferencesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _preferences = MutableStateFlow(read())
    val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

    private fun read(): UserPreferences {
        val themeName = prefs.getString(KEY_THEME, ThemeMode.SYSTEM.name)
        val theme = ThemeMode.entries.firstOrNull { it.name == themeName } ?: ThemeMode.SYSTEM
        return UserPreferences(
            displayName = prefs.getString(KEY_NAME, "You").orEmpty().ifBlank { "You" },
            themeMode = theme,
            callTonesEnabled = prefs.getBoolean(KEY_TONES, true),
        )
    }

    fun setDisplayName(name: String) {
        val clean = name.trim().ifBlank { "You" }
        prefs.edit().putString(KEY_NAME, clean).apply()
        _preferences.value = _preferences.value.copy(displayName = clean)
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _preferences.value = _preferences.value.copy(themeMode = mode)
    }

    fun setCallTonesEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TONES, enabled).apply()
        _preferences.value = _preferences.value.copy(callTonesEnabled = enabled)
    }

    companion object {
        private const val PREFS_NAME = "varta_prefs"
        private const val KEY_NAME = "display_name"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_TONES = "call_tones"
    }
}
