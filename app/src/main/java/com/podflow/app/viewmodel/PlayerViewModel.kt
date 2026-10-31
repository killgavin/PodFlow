package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.di.AppContainer
import com.podflow.app.domain.AppSettings
import com.podflow.app.domain.Episode
import com.podflow.app.download.DownloadState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(private val container: AppContainer) : ViewModel() {

    private val connection = container.playbackConnection
    private val repository = container.subscriptionRepository

    val playback = connection.state

    val episode: StateFlow<Episode?> = playback
        .map { it.episodeId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else repository.observeEpisode(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val downloadState: StateFlow<DownloadState?> = combine(
        container.downloadRepository.states,
        playback,
    ) { states, state ->
        state.episodeId?.let { states[it] }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<AppSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun togglePlayPause() = connection.togglePlayPause()

    fun seekTo(positionMs: Long) = connection.seekTo(positionMs)

    fun rewind() = connection.seekBy(-settings.value.seekBackSeconds * 1_000L)

    fun forward() = connection.seekBy(settings.value.seekForwardSeconds * 1_000L)

    fun setSpeed(speed: Float) {
        connection.setSpeed(speed)
        viewModelScope.launch { container.settingsRepository.setPlaybackSpeed(speed) }
    }

    fun clearError() = connection.clearError()

    /** Re-prepares the failed item; also used after transient network errors. */
    fun retry() {
        val current = episode.value ?: return
        connection.clearError()
        connection.playEpisode(current, playback.value.artist.orEmpty())
    }

    fun downloadCurrent() {
        val current = episode.value ?: return
        viewModelScope.launch {
            try {
                container.downloadRepository.enqueue(current)
            } catch (e: PodcastException) {
                _message.value = e.message
            } catch (e: Exception) {
                _message.value = "下載失敗：${e.message ?: "未知錯誤"}"
            }
        }
    }

    fun removeCurrentDownload() {
        val id = playback.value.episodeId ?: return
        viewModelScope.launch {
            runCatching { container.downloadRepository.remove(id) }
                .onFailure { _message.value = "刪除下載失敗" }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
