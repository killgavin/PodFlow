package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.di.AppContainer
import com.podflow.app.domain.Episode
import com.podflow.app.domain.Podcast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PodcastDetailViewModel(
    private val container: AppContainer,
    private val podcastId: String,
) : ViewModel() {

    private val repository = container.subscriptionRepository

    val podcast: StateFlow<Podcast?> = repository.observePodcast(podcastId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val episodes: StateFlow<List<Episode>> = repository.observeEpisodes(podcastId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloads = container.downloadRepository.states
    val playback = container.playbackConnection.state

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                when (val result = repository.refresh(podcastId)) {
                    is com.podflow.app.data.repository.RefreshResult.Updated ->
                        _message.value = buildString {
                            append(
                                if (result.newEpisodes > 0) {
                                    "新增 ${result.newEpisodes} 集"
                                } else {
                                    "已是最新內容"
                                },
                            )
                            if (result.totalEpisodes == 0) append("；目前沒有可播放的集數")
                            if (result.skippedItemCount > 0) {
                                append("；另有 ${result.skippedItemCount} 集因缺少可用音訊被略過")
                            }
                        }
                    is com.podflow.app.data.repository.RefreshResult.NotModified ->
                        _message.value = "已是最新內容"
                }
            } catch (e: PodcastException) {
                _message.value = e.message
            } catch (e: Exception) {
                _message.value = "更新失敗：${e.message ?: "未知錯誤"}"
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun unsubscribe(onFinished: () -> Unit) {
        viewModelScope.launch {
            try {
                container.downloadRepository.removeAllForPodcast(podcastId)
                repository.unsubscribe(podcastId)
                onFinished()
            } catch (e: Exception) {
                _message.value = "取消訂閱失敗：${e.message ?: "未知錯誤"}"
            }
        }
    }

    fun play(episode: Episode) {
        container.playbackConnection.playEpisode(episode, podcast.value?.title.orEmpty())
    }

    fun download(episode: Episode) {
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

    fun removeDownload(episodeId: String) {
        viewModelScope.launch {
            runCatching { container.downloadRepository.remove(episodeId) }
                .onFailure { _message.value = "刪除下載失敗" }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
