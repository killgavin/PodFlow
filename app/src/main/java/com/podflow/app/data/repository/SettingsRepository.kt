package com.podflow.app.data.repository

import com.podflow.app.data.local.SettingsDataStore
import com.podflow.app.domain.AppSettings
import kotlinx.coroutines.flow.Flow

class SettingsRepository(private val store: SettingsDataStore) {

    val settings: Flow<AppSettings> = store.settings

    suspend fun setPlaybackSpeed(speed: Float) = store.setPlaybackSpeed(speed)

    suspend fun setSeekBackSeconds(seconds: Int) = store.setSeekBackSeconds(seconds)

    suspend fun setSeekForwardSeconds(seconds: Int) = store.setSeekForwardSeconds(seconds)

    suspend fun setAllowMeteredDownloads(allow: Boolean) = store.setAllowMeteredDownloads(allow)
}
