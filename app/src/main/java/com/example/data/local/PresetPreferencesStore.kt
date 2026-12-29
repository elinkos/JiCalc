package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.engine.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "axiom_presets")

enum class ThemePreference(val label: String) {
    SYSTEM("跟随系统"),
    DARK("深色精密模式"),
    LIGHT("浅色实验室模式"),
}

class PresetPreferencesStore(private val context: Context) {

    private object Keys {
        val ZHAO_DEF = stringPreferencesKey("zhao_def")
        val BILLION_SCALE = stringPreferencesKey("billion_scale")
        val GAME_PRESET = stringPreferencesKey("game_preset")
        val ANGLE_MODE = stringPreferencesKey("angle_mode")
        val ROUNDING = stringPreferencesKey("rounding")
        val PRECISION = intPreferencesKey("precision")
        val LATE_SMALL_EXT = booleanPreferencesKey("late_small_ext")
        val THEME_PREF = stringPreferencesKey("theme_pref")
        val AI_PRESET_ID = stringPreferencesKey("ai_preset_id")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
    }

    data class StoredAiConfig(
        val presetId: String = "DISABLED",
        val baseUrl: String = "",
        val model: String = "",
        val apiKey: String = "",
    )

    val presetConfigFlow: Flow<CalcPresetConfig> = context.dataStore.data.map { prefs ->
        CalcPresetConfig(
            zhaoDefinition = prefs[Keys.ZHAO_DEF]?.let { runCatching { ZhaoDefinition.valueOf(it) }.getOrNull() }
                ?: ZhaoDefinition.WANJIN_1E12,
            billionScale = prefs[Keys.BILLION_SCALE]?.let { runCatching { BillionScale.valueOf(it) }.getOrNull() }
                ?: BillionScale.SHORT_1E9,
            gamePreset = prefs[Keys.GAME_PRESET]?.let { runCatching { GameSuffixPreset.valueOf(it) }.getOrNull() }
                ?: GameSuffixPreset.IDLE_AA,
            angleMode = prefs[Keys.ANGLE_MODE]?.let { runCatching { AngleMode.valueOf(it) }.getOrNull() }
                ?: AngleMode.RAD,
            roundingPolicy = prefs[Keys.ROUNDING]?.let { runCatching { RoundingPolicy.valueOf(it) }.getOrNull() }
                ?: RoundingPolicy.HALF_EVEN,
            precisionDigits = prefs[Keys.PRECISION] ?: 50,
            enableLateSmallExtensions = prefs[Keys.LATE_SMALL_EXT] ?: false,
        )
    }

    val themeFlow: Flow<ThemePreference> = context.dataStore.data.map { prefs ->
        prefs[Keys.THEME_PREF]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
            ?: ThemePreference.DARK
    }

    val aiConfigFlow: Flow<StoredAiConfig> = context.dataStore.data.map { prefs ->
        StoredAiConfig(
            presetId = prefs[Keys.AI_PRESET_ID] ?: "DISABLED",
            baseUrl = prefs[Keys.AI_BASE_URL] ?: "",
            model = prefs[Keys.AI_MODEL] ?: "",
            apiKey = prefs[Keys.AI_API_KEY] ?: "",
        )
    }

    suspend fun updateZhao(zhao: ZhaoDefinition) {
        context.dataStore.edit { it[Keys.ZHAO_DEF] = zhao.name }
    }

    suspend fun updateBillionScale(scale: BillionScale) {
        context.dataStore.edit { it[Keys.BILLION_SCALE] = scale.name }
    }

    suspend fun updateGamePreset(preset: GameSuffixPreset) {
        context.dataStore.edit { it[Keys.GAME_PRESET] = preset.name }
    }

    suspend fun updateAngleMode(mode: AngleMode) {
        context.dataStore.edit { it[Keys.ANGLE_MODE] = mode.name }
    }

    suspend fun updateRoundingPolicy(policy: RoundingPolicy) {
        context.dataStore.edit { it[Keys.ROUNDING] = policy.name }
    }

    suspend fun updatePrecision(digits: Int) {
        context.dataStore.edit { it[Keys.PRECISION] = digits.coerceIn(16, 100) }
    }

    suspend fun updateLateSmallExtensions(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LATE_SMALL_EXT] = enabled }
    }

    suspend fun updateTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME_PREF] = theme.name }
    }

    suspend fun updateAiConfig(presetId: String, baseUrl: String, model: String, apiKey: String) {
        context.dataStore.edit {
            it[Keys.AI_PRESET_ID] = presetId
            it[Keys.AI_BASE_URL] = baseUrl.trim()
            it[Keys.AI_MODEL] = model.trim()
            it[Keys.AI_API_KEY] = apiKey.trim()
        }
    }
}
