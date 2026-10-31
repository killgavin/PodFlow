package com.podflow.app.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.local.entity.DownloadRecordEntity
import com.podflow.app.data.remote.PodcastErrorKind
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.data.repository.SettingsRepository
import com.podflow.app.domain.Episode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

enum class DownloadStatus { QUEUED, DOWNLOADING, COMPLETED, FAILED, STOPPED, REMOVING, RESTARTING }

data class DownloadState(
    val episodeId: String,
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val contentLength: Long,
    val percent: Float,
    val failureReason: Int,
)

/**
 * Wraps Media3's DownloadManager. Media3's DownloadIndex is the only authority for download
 * progress and file state; Room only stores a lightweight episode -> request snapshot.
 */
class DownloadRepository(
    private val context: Context,
    private val downloadManager: DownloadManager,
    private val database: PodFlowDatabase,
    private val cache: Cache,
    private val settingsRepository: SettingsRepository,
    private val cacheDir: File,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    private val listener = object : DownloadManager.Listener {
        override fun onInitialized(downloadManager: DownloadManager) {
            refresh()
        }

        override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
            refresh()
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            refresh()
        }
    }

    fun start() {
        downloadManager.addListener(listener)
        downloadManager.resumeDownloads()
        refresh()
    }

    fun refresh() {
        scope.launch {
            val downloads = readIndex()
            _states.value = downloads.associate { download ->
                download.request.id to DownloadState(
                    episodeId = download.request.id,
                    status = download.state.toStatus(),
                    bytesDownloaded = download.bytesDownloaded,
                    contentLength = download.contentLength,
                    percent = if (download.percentDownloaded >= 0f) download.percentDownloaded else 0f,
                    failureReason = download.failureReason,
                )
            }
        }
    }

    suspend fun enqueue(episode: Episode) {
        val allowMetered = settingsRepository.settings.first().allowMeteredDownloads
        val network = NetworkStatus.check(context)
        if (!network.connected) {
            throw PodcastException(PodcastErrorKind.NETWORK, "目前沒有網路連線，無法下載")
        }
        if (network.metered && !allowMetered) {
            throw PodcastException(
                PodcastErrorKind.NETWORK,
                "目前使用行動網路；請連接 Wi-Fi，或到設定允許行動網路下載",
            )
        }
        val available = cacheDir.usableSpace
        if (available > 0 && available < MIN_FREE_BYTES) {
            throw PodcastException(PodcastErrorKind.STORAGE, "儲存空間不足，請先清理後再下載")
        }

        val request = DownloadRequest.Builder(episode.id, Uri.parse(episode.audioUrl))
            .setMimeType("audio/mpeg")
            .setCustomCacheKey(episode.id)
            .setData(episode.id.toByteArray())
            .build()
        DownloadService.sendAddDownload(context, PodFlowDownloadService::class.java, request, false)
        database.downloadRecordDao().upsert(
            DownloadRecordEntity(
                episodeId = episode.id,
                requestedAt = System.currentTimeMillis(),
                lastKnownState = "REQUESTED",
            ),
        )
        refresh()
    }

    suspend fun remove(episodeId: String) {
        DownloadService.sendRemoveDownload(context, PodFlowDownloadService::class.java, episodeId, false)
        database.downloadRecordDao().deleteById(episodeId)
        refresh()
    }

    suspend fun removeAllForPodcast(podcastId: String) {
        val episodes = database.episodeDao().getByPodcast(podcastId)
        episodes.forEach { episode ->
            DownloadService.sendRemoveDownload(context, PodFlowDownloadService::class.java, episode.id, false)
        }
        database.downloadRecordDao().deleteByPodcast(podcastId)
        refresh()
    }

    /** Reconciles Room download records with the Media3 DownloadIndex and removes orphan files. */
    suspend fun reconcile() {
        val downloads = readIndex()
        val indexIds = downloads.map { it.request.id }.toSet()
        val dao = database.downloadRecordDao()

        dao.getAll().filter { it.episodeId !in indexIds }.forEach { dao.deleteById(it.episodeId) }

        for (download in downloads) {
            if (dao.getById(download.request.id) == null) {
                dao.upsert(
                    DownloadRecordEntity(
                        episodeId = download.request.id,
                        requestedAt = download.startTimeMs,
                        lastKnownState = download.state.toStatus().name,
                    ),
                )
            }
            if (database.episodeDao().getById(download.request.id) == null) {
                downloadManager.removeDownload(download.request.id)
            }
        }
        refresh()
    }

    fun cacheUsedBytes(): Long = cache.cacheSpace

    fun deviceFreeBytes(): Long = cacheDir.usableSpace

    private fun readIndex(): List<Download> = runCatching {
        downloadManager.downloadIndex.getDownloads().use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.download)
                }
            }
        }
    }.getOrDefault(emptyList())

    private fun Int.toStatus(): DownloadStatus = when (this) {
        Download.STATE_QUEUED -> DownloadStatus.QUEUED
        Download.STATE_DOWNLOADING -> DownloadStatus.DOWNLOADING
        Download.STATE_COMPLETED -> DownloadStatus.COMPLETED
        Download.STATE_FAILED -> DownloadStatus.FAILED
        Download.STATE_STOPPED -> DownloadStatus.STOPPED
        Download.STATE_REMOVING -> DownloadStatus.REMOVING
        Download.STATE_RESTARTING -> DownloadStatus.RESTARTING
        else -> DownloadStatus.QUEUED
    }

    companion object {
        private const val MIN_FREE_BYTES = 50L * 1024 * 1024
    }
}

/** Connectivity helper used to enforce the Wi-Fi-only download default. */
object NetworkStatus {

    data class Status(val connected: Boolean, val metered: Boolean)

    fun check(context: Context): Status {
        val manager = context.getSystemService(ConnectivityManager::class.java)
            ?: return Status(connected = false, metered = true)
        val network = manager.activeNetwork ?: return Status(connected = false, metered = true)
        val capabilities = manager.getNetworkCapabilities(network)
            ?: return Status(connected = false, metered = true)
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return Status(connected = false, metered = true)
        }
        val unmetered = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        return Status(connected = true, metered = !unmetered)
    }
}
