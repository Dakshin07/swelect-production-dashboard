package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.Station
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "solar_report_prefs")

class AppPreferences(private val context: Context) {

    private val keyActiveStation = stringPreferencesKey("active_station")
    private val keyIsDarkTheme = booleanPreferencesKey("is_dark_theme")

    val isDarkThemeFlow: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[keyIsDarkTheme] ?: true
    }

    suspend fun getActiveStation(): Station {
        val raw = context.dataStore.data.first()[keyActiveStation]
        return Station.fromDisplayName(raw)
    }

    suspend fun setActiveStation(station: Station) {
        context.dataStore.edit { prefs ->
            prefs[keyActiveStation] = station.displayName
        }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[keyIsDarkTheme] = isDark
        }
    }
}
