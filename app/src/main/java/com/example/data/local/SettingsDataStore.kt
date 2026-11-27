package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.ReasoningDepth
import com.example.domain.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aetherSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "aether_settings")

data class UserSettings(
    val themePreference: ThemePreference = ThemePreference.DARK,
    val defaultReasoningDepth: ReasoningDepth = ReasoningDepth.BALANCED,
    val expandThinkingByDefault: Boolean = true,
    val dynamicColorEnabled: Boolean = false
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val REASONING_DEPTH = stringPreferencesKey("default_reasoning_depth")
        val EXPAND_THINKING = booleanPreferencesKey("expand_thinking_by_default")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")
    }

    val settingsFlow: Flow<UserSettings> = context.aetherSettingsStore.data.map { prefs ->
        val theme = prefs[Keys.THEME]?.let { raw ->
            ThemePreference.entries.firstOrNull { it.name == raw }
        } ?: ThemePreference.DARK
        val depth = prefs[Keys.REASONING_DEPTH]?.let { raw ->
            ReasoningDepth.entries.firstOrNull { it.name == raw }
        } ?: ReasoningDepth.BALANCED
        val expandThinking = prefs[Keys.EXPAND_THINKING] ?: true
        val dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false

        UserSettings(
            themePreference = theme,
            defaultReasoningDepth = depth,
            expandThinkingByDefault = expandThinking,
            dynamicColorEnabled = dynamicColor
        )
    }

    suspend fun setThemePreference(preference: ThemePreference) {
        context.aetherSettingsStore.edit { it[Keys.THEME] = preference.name }
    }

    suspend fun setDefaultReasoningDepth(depth: ReasoningDepth) {
        context.aetherSettingsStore.edit { it[Keys.REASONING_DEPTH] = depth.name }
    }

    suspend fun setExpandThinkingByDefault(expanded: Boolean) {
        context.aetherSettingsStore.edit { it[Keys.EXPAND_THINKING] = expanded }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.aetherSettingsStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }
}
