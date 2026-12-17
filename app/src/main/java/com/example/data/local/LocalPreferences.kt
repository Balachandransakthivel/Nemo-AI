package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "nemo_preferences")

class LocalPreferences(private val context: Context) {
    private val darkModeKey = booleanPreferencesKey("dark_mode_override")

    val isDarkMode: Flow<Boolean?> = context.dataStore.data.map { prefs ->
        if (prefs.contains(darkModeKey)) prefs[darkModeKey] else null
    }

    suspend fun setDarkMode(enabled: Boolean?) {
        context.dataStore.edit { prefs ->
            if (enabled == null) {
                prefs.remove(darkModeKey)
            } else {
                prefs[darkModeKey] = enabled
            }
        }
    }
}
