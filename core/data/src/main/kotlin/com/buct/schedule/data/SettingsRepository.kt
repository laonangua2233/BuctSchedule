package com.buct.schedule.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "buct_settings")

class SettingsRepository(private val context: Context) {

    val activeTermId: Flow<Long?> = context.dataStore.data.map { it[KEY_ACTIVE_TERM] }
    val reminderEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_REMINDER_ENABLED] ?: true }
    val reminderMinutes: Flow<Int> = context.dataStore.data.map { it[KEY_REMINDER_MINUTES] ?: 15 }
    val fluidCloudEnabled: Flow<Boolean> = context.dataStore.data.map { it[KEY_FLUID_CLOUD] ?: true }
    val cardBgMode: Flow<String> = context.dataStore.data.map { it[KEY_CARD_BG] ?: "auto" }
    val cardTextMode: Flow<String> = context.dataStore.data.map { it[KEY_CARD_TEXT] ?: "auto" }

    suspend fun setActiveTermId(id: Long?) {
        context.dataStore.edit { prefs ->
            if (id == null) prefs.remove(KEY_ACTIVE_TERM) else prefs[KEY_ACTIVE_TERM] = id
        }
    }

    suspend fun setReminderEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_REMINDER_ENABLED] = enabled }
    }

    suspend fun setReminderMinutes(minutes: Int) {
        context.dataStore.edit { it[KEY_REMINDER_MINUTES] = minutes.coerceIn(1, 120) }
    }

    suspend fun setFluidCloudEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_FLUID_CLOUD] = enabled }
    }

    suspend fun setCardBgMode(mode: String) {
        context.dataStore.edit { it[KEY_CARD_BG] = mode }
    }

    suspend fun setCardTextMode(mode: String) {
        context.dataStore.edit { it[KEY_CARD_TEXT] = mode }
    }

    companion object {
        private val KEY_ACTIVE_TERM = longPreferencesKey("active_term_id")
        private val KEY_REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val KEY_REMINDER_MINUTES = intPreferencesKey("reminder_minutes")
        private val KEY_FLUID_CLOUD = booleanPreferencesKey("fluid_cloud_enabled")
        private val KEY_CARD_BG = stringPreferencesKey("card_bg_mode")
        private val KEY_CARD_TEXT = stringPreferencesKey("card_text_mode")
    }
}
