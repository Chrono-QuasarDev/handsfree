package com.handsfree.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.handsfreeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "handsfree_prefs",
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class UserPrefs(
    val onboardingCompleted: Boolean = false,
    val disclosureAccepted: Boolean = false,
    val stepDelayMs: Long = 1_000L,
    val highContrastMode: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val preferredSimByCarrier: Map<String, Int> = emptyMap(),
    val phonePermissionPrompted: Boolean = false,
)

/**
 * Offline-only local preferences backed by AndroidX DataStore.
 * Survives rotation, background kills, and app restarts.
 */
class AppPreferences(private val context: Context) {

    val prefs: Flow<UserPrefs> = context.handsfreeDataStore.data.map { p ->
        val theme = p[KEY_THEME_MODE]
            ?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() }
            ?: ThemeMode.LIGHT
        val simPrefs = buildMap {
            p[KEY_SIM_MTN]?.let { put("620-01", it) }
            p[KEY_SIM_TELECEL]?.let { put("620-02", it) }
            p[KEY_SIM_AT]?.let { put("620-03", it) }
        }
        UserPrefs(
            onboardingCompleted = p[KEY_ONBOARDING_DONE] ?: false,
            disclosureAccepted = p[KEY_DISCLOSURE_ACCEPTED] ?: false,
            stepDelayMs = p[KEY_STEP_DELAY_MS] ?: 1_000L,
            highContrastMode = p[KEY_HIGH_CONTRAST] ?: false,
            themeMode = theme,
            preferredSimByCarrier = simPrefs,
            phonePermissionPrompted = p[KEY_PHONE_PERMISSION_PROMPTED] ?: false,
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.handsfreeDataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    suspend fun setDisclosureAccepted(accepted: Boolean) {
        context.handsfreeDataStore.edit { it[KEY_DISCLOSURE_ACCEPTED] = accepted }
    }

    suspend fun setStepDelayMs(delayMs: Long) {
        context.handsfreeDataStore.edit { it[KEY_STEP_DELAY_MS] = delayMs.coerceIn(0L, 5_000L) }
    }

    suspend fun setHighContrastMode(enabled: Boolean) {
        context.handsfreeDataStore.edit { it[KEY_HIGH_CONTRAST] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.handsfreeDataStore.edit { it[KEY_THEME_MODE] = mode.name }
    }

    suspend fun setPhonePermissionPrompted(prompted: Boolean) {
        context.handsfreeDataStore.edit { it[KEY_PHONE_PERMISSION_PROMPTED] = prompted }
    }

    suspend fun setPreferredSim(mccMnc: String, subscriptionId: Int?) {
        val key = when (mccMnc) {
            "620-01" -> KEY_SIM_MTN
            "620-02" -> KEY_SIM_TELECEL
            "620-03" -> KEY_SIM_AT
            else -> return
        }
        context.handsfreeDataStore.edit { prefs ->
            if (subscriptionId == null) prefs.remove(key) else prefs[key] = subscriptionId
        }
    }

    private companion object {
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_DISCLOSURE_ACCEPTED = booleanPreferencesKey("disclosure_accepted")
        val KEY_STEP_DELAY_MS = longPreferencesKey("step_delay_ms")
        val KEY_HIGH_CONTRAST = booleanPreferencesKey("high_contrast")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_PHONE_PERMISSION_PROMPTED = booleanPreferencesKey("phone_permission_prompted")
        val KEY_SIM_MTN = intPreferencesKey("sim_mtn")
        val KEY_SIM_TELECEL = intPreferencesKey("sim_telecel")
        val KEY_SIM_AT = intPreferencesKey("sim_at")
    }
}
