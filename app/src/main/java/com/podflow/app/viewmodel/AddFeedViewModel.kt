package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.data.repository.SubscriptionResult
import com.podflow.app.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddFeedUiState(
    val input: String = "",
    val isSubmitting: Boolean = false,
    val error: String? = null,
    val successMessage: String? = null,
    val subscribedPodcastId: String? = null,
)

class AddFeedViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AddFeedUiState())
    val state: StateFlow<AddFeedUiState> = _state.asStateFlow()

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value, error = null) }
    }

    fun clearMessages() {
        _state.update { it.copy(error = null, successMessage = null) }
    }

    fun submit() {
        val current = _state.value
        if (current.isSubmitting) return
        val input = current.input.trim()
        if (input.isEmpty()) {
            _state.update { it.copy(error = "請輸入 RSS 或 Apple Podcasts 網址") }
            return
        }

        _state.update { it.copy(isSubmitting = true, error = null, successMessage = null) }
        viewModelScope.launch {
            try {
                when (val result = container.subscriptionRepository.subscribe(input)) {
                    is SubscriptionResult.Subscribed -> _state.update {
                        it.copy(
                            isSubmitting = false,
                            input = "",
                            successMessage = buildString {
                                append("已訂閱「${result.title}」，共 ${result.episodeCount} 集")
                                if (result.episodeCount == 0) append("；目前沒有可播放的集數")
                                if (result.skippedItemCount > 0) {
                                    append("；另有 ${result.skippedItemCount} 集因缺少可用音訊被略過")
                                }
                            },
                            subscribedPodcastId = result.podcastId,
                        )
                    }
                    is SubscriptionResult.AlreadySubscribed -> _state.update {
                        it.copy(
                            isSubmitting = false,
                            successMessage = buildString {
                                append("「${result.title}」已在訂閱清單中")
                                if (result.episodeCount == 0 && result.skippedItemCount > 0) {
                                    append("；目前沒有可播放的集數")
                                }
                                if (result.skippedItemCount > 0) {
                                    append("；另有 ${result.skippedItemCount} 集因缺少可用音訊被略過")
                                }
                            },
                            subscribedPodcastId = result.podcastId,
                        )
                    }
                }
            } catch (e: PodcastException) {
                _state.update { it.copy(isSubmitting = false, error = e.message) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(isSubmitting = false, error = "訂閱失敗：${e.message ?: "未知錯誤"}")
                }
            }
        }
    }
}
