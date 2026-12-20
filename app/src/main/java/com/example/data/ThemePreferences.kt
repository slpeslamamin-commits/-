package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.themeDataStore by preferencesDataStore(name = "rabti_prefs")

class ThemePreferences(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")

    val themeModeFlow: Flow<String> = context.themeDataStore.data.map { prefs ->
        val value = prefs[themeModeKey] ?: "system"
        if (value in listOf("system", "light", "dark")) value else "system"
    }

    suspend fun setThemeMode(mode: String) {
        val safeMode = if (mode in listOf("system", "light", "dark")) mode else "system"
        context.themeDataStore.edit { prefs ->
            prefs[themeModeKey] = safeMode
        }
    }
}
