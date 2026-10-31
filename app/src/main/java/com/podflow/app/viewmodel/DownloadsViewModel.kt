package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.di.AppContainer
import com.podflow.app.domain.AppSettings
import com.podflow.app.domain.DownloadedEpisode
import com.podflow.app.domain.Episode
import com.podflow.app.download.DownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StorageInfo(
    val cacheUsedBytes: Long = 0,
    val deviceFreeBytes: Long = 0,
)

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    val items: StateFlow<List<DownloadedEpisode>> =
        container.subscriptionRepository.observeDownloadedEpisodes()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val states: StateFlow<Map<String, DownloadState>> = container.downloadRepository.states
    val settings: StateFlow<AppSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val playback = container.playbackConnection.state

    private val _storage = MutableStateFlow(StorageInfo())
    val storage: StateFlow<StorageInfo> = _storage.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refreshStorage()
        container.downloadRepository.refresh()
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

    fun remove(episodeId: String) {
        viewModelScope.launch {
            runCatching { container.downloadRepository.remove(episodeId) }
                .onFailure { _message.value = "刪除下載失敗" }
            refreshStorage()
        }
    }

    fun retry(episode: Episode) {
        viewModelScope.launch {
            try {
                container.downloadRepository.enqueue(episode)
            } catch (e: PodcastException) {
                _message.value = e.message
            } catch (e: Exception) {
                _message.value = "下載失敗：${e.message ?: "未知錯誤"}"
            }
        }
    }

    fun setAllowMeteredDownloads(allow: Boolean) {
        viewModelScope.launch { container.settingsRepository.setAllowMeteredDownloads(allow) }
    }

    fun play(episode: Episode, podcastTitle: String) {
        container.playbackConnection.playEpisode(episode, podcastTitle)
    }

    fun consumeMessage() {
        _message.value = null
    }
}
