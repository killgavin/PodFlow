package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.BuildConfig
import com.podflow.app.di.AppContainer
import com.podflow.app.domain.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<AppSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _storage = MutableStateFlow(StorageInfo())
    val storage: StateFlow<StorageInfo> = _storage.asStateFlow()

    val appVersion: String = BuildConfig.VERSION_NAME

    init {
        refreshStorage()
    }

    fun refreshStorage() {
        viewModelScope.launch {
            _storage.value = withContext(Dispatchers.IO) {
                StorageInfo(
                    cacheUsedBytes = container.downloadRepository.cacheUsedBytes(),
                    deviceFreeBytes = container.downloadRepository.deviceFreeBytes(),
                )
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        viewModelScope.launch { container.settingsRepository.setPlaybackSpeed(speed) }
    }

    fun setSeekBackSeconds(seconds: Int) {
        viewModelScope.launch { container.settingsRepository.setSeekBackSeconds(seconds) }
    }

    fun setSeekForwardSeconds(seconds: Int) {
        viewModelScope.launch { container.settingsRepository.setSeekForwardSeconds(seconds) }
    }

    fun setAllowMeteredDownloads(allow: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAllowMeteredDownloads(allow) }
    }
}
