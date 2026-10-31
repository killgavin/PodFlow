package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.di.AppContainer
import com.podflow.app.domain.PodcastSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    private val repository = container.subscriptionRepository

    val podcasts: StateFlow<List<PodcastSummary>> = repository.observePodcasts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playback = container.playbackConnection.state

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        if (container.claimInitialRefresh()) {
            viewModelScope.launch {
                runCatching { repository.refreshStale() }
            }
        }
    }

    fun refreshAll() {
        if (_isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            try {
                val summary = repository.refreshAll()
                _message.value = buildString {
                    append("更新完成：")
                    append("${summary.updated} 個節目有更新")
                    if (summary.notModified > 0) append("、${summary.notModified} 個未變更")
                    if (summary.failed > 0) append("、${summary.failed} 個失敗")
                }
            } catch (e: Exception) {
                _message.value = "更新失敗：${e.message ?: "未知錯誤"}"
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}
