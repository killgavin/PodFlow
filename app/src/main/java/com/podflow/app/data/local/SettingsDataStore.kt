package com.podflow.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.podflow.app.domain.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * DataStore-backed settings. Only user preferences live here; no secrets are stored.
 */
class SettingsDataStore(private val context: Context) {

    private object Keys {
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val SEEK_BACK_SECONDS = intPreferencesKey("seek_back_seconds")
        val SEEK_FORWARD_SECONDS = intPreferencesKey("seek_forward_seconds")
        val ALLOW_METERED_DOWNLOADS = booleanPreferencesKey("allow_metered_downloads")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
            seekBackSeconds = prefs[Keys.SEEK_BACK_SECONDS] ?: 15,
            seekForwardSeconds = prefs[Keys.SEEK_FORWARD_SECONDS] ?: 30,
            allowMeteredDownloads = prefs[Keys.ALLOW_METERED_DOWNLOADS] ?: false,
        )
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.settingsDataStore.edit { it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.75f, 2.0f) }
    }

    suspend fun setSeekBackSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.SEEK_BACK_SECONDS] = seconds.coerceIn(5, 60) }
    }

    suspend fun setSeekForwardSeconds(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.SEEK_FORWARD_SECONDS] = seconds.coerceIn(5, 120) }
    }

    suspend fun setAllowMeteredDownloads(allow: Boolean) {
        context.settingsDataStore.edit { it[Keys.ALLOW_METERED_DOWNLOADS] = allow }
    }
}
