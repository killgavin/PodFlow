package com.podflow.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.podflow.app.di.AppContainer

/**
 * Manual ViewModel factory. Keeps the app free of DI frameworks while still giving each screen a
 * properly scoped ViewModel.
 */
class PodFlowViewModelFactory(
    private val container: AppContainer,
    private val podcastId: String? = null,
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val viewModel: ViewModel = when {
            modelClass.isAssignableFrom(LibraryViewModel::class.java) -> LibraryViewModel(container)
            modelClass.isAssignableFrom(AddFeedViewModel::class.java) -> AddFeedViewModel(container)
            modelClass.isAssignableFrom(PodcastDetailViewModel::class.java) ->
                PodcastDetailViewModel(container, requireNotNull(podcastId) { "podcastId is required" })
            modelClass.isAssignableFrom(PlayerViewModel::class.java) -> PlayerViewModel(container)
            modelClass.isAssignableFrom(DownloadsViewModel::class.java) -> DownloadsViewModel(container)
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container)
            else -> error("Unknown ViewModel: ${modelClass.name}")
        }
        @Suppress("UNCHECKED_CAST")
        return viewModel as T
    }
}
