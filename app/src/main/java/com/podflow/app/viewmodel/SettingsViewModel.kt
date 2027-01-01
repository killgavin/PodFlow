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

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun consumeMessage() {
        _message.value = null
    }

    /** OPML text for the document-creation picker; only subscription URLs are exported. */
    suspend fun buildOpmlExport(): String =
        com.podflow.app.data.remote.Opml.build(container.subscriptionRepository.listFeedUrls())

    /** Self-update state shown in the About section; failures become a readable message. */
    sealed interface UpdateState {
        data object Idle : UpdateState
        data object Checking : UpdateState
        data object UpToDate : UpdateState
        data class Available(val info: com.podflow.app.update.UpdateInfo) : UpdateState
        data object Downloading : UpdateState
        data class ReadyToInstall(val apkPath: String) : UpdateState
        data class Failed(val message: String) : UpdateState
    }

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    fun checkForUpdate() {
        if (_updateState.value is UpdateState.Checking ||
            _updateState.value is UpdateState.Downloading
        ) return
        _updateState.value = UpdateState.Checking
        viewModelScope.launch {
            _updateState.value = try {
                val info = container.updateManager.checkForUpdate()
                if (info == null) UpdateState.UpToDate else UpdateState.Available(info)
            } catch (e: Exception) {
                UpdateState.Failed("檢查更新失敗：${e.message ?: "網路錯誤"}")
            }
        }
    }

    fun downloadUpdate() {
        val info = (_updateState.value as? UpdateState.Available)?.info ?: return
        _updateState.value = UpdateState.Downloading
        viewModelScope.launch {
            _updateState.value = try {
                val apk = container.updateManager.downloadApk(info)
                UpdateState.ReadyToInstall(apk.absolutePath)
            } catch (e: Exception) {
                UpdateState.Failed("下載更新失敗：${e.message ?: "網路錯誤"}")
            }
        }
    }

    fun canInstallPackages(): Boolean = container.updateManager.canInstallPackages()

    fun installIntent(apkPath: String): android.content.Intent =
        container.updateManager.installIntent(java.io.File(apkPath))

    fun installPermissionSettingsIntent(): android.content.Intent =
        container.updateManager.installPermissionSettingsIntent()

    fun importOpml(text: String) {
        viewModelScope.launch {
            try {
                val summary = container.subscriptionRepository.importOpml(text)
                _message.value = buildString {
                    append("OPML 匯入完成：新增 ${summary.subscribed} 個")
                    if (summary.alreadySubscribed > 0) append("、已訂閱 ${summary.alreadySubscribed} 個")
                    if (summary.failed > 0) append("、失敗 ${summary.failed} 個")
                    if (summary.subscribed == 0 && summary.alreadySubscribed == 0 && summary.failed == 0) {
                        append("（檔案中沒有訂閱網址）")
                    }
                }
            } catch (e: Exception) {
                _message.value = "OPML 匯入失敗：${e.message ?: "未知錯誤"}"
            }
        }
    }
}
