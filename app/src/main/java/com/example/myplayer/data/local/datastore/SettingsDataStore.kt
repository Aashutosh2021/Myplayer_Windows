package com.example.myplayer.data.local.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "app_settings")

@Singleton
open class SettingsDataStore internal constructor(
    context: Context?,
    @Suppress("UNUSED_PARAMETER") isTest: Boolean
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, false)

    constructor() : this(null, true)

    private val dataStore = context?.dataStore

    companion object {
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val USER_NAME = stringPreferencesKey("user_display_name")
        val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
        val UI_THEME = stringPreferencesKey("app_ui_theme")
        val CRIMSON_PALETTE = stringPreferencesKey("crimson_custom_palette")
    }

    open val isAutoplayEnabled: Flow<Boolean> = dataStore?.data?.map { preferences ->
        preferences[AUTOPLAY_ENABLED] ?: true
    } ?: kotlinx.coroutines.flow.flowOf(true)

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        dataStore?.edit { preferences ->
            preferences[AUTOPLAY_ENABLED] = enabled
        }
    }

    val userName: Flow<String> = dataStore?.data?.map { preferences ->
        preferences[USER_NAME] ?: "Alex Rivera"
    } ?: kotlinx.coroutines.flow.flowOf("Alex Rivera")

    suspend fun setUserName(name: String) {
        dataStore?.edit { preferences ->
            preferences[USER_NAME] = name.trim().ifBlank { "User" }
        }
    }

    val isDarkMode: Flow<Boolean> = dataStore?.data?.map { preferences ->
        preferences[IS_DARK_MODE] ?: (java.time.LocalTime.now().hour < 6 || java.time.LocalTime.now().hour >= 18)
    } ?: kotlinx.coroutines.flow.flowOf(false)

    suspend fun setDarkMode(isDark: Boolean) {
        dataStore?.edit { preferences ->
            preferences[IS_DARK_MODE] = isDark
        }
    }

    open val uiThemeKey: Flow<String> = dataStore?.data?.map { preferences ->
        preferences[UI_THEME] ?: "original"
    } ?: kotlinx.coroutines.flow.flowOf("original")

    suspend fun setUiThemeKey(key: String) {
        dataStore?.edit { preferences ->
            preferences[UI_THEME] = key
        }
    }

    open val crimsonPaletteSerialized: Flow<String> = dataStore?.data?.map { preferences ->
        preferences[CRIMSON_PALETTE] ?: ""
    } ?: kotlinx.coroutines.flow.flowOf("")

    suspend fun setCrimsonPaletteSerialized(serialized: String) {
        dataStore?.edit { preferences ->
            preferences[CRIMSON_PALETTE] = serialized
        }
    }
}
