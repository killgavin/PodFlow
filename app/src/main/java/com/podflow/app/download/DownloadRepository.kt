package com.podflow.app.download

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.Requirements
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
        // Media3 enforces the network requirement continuously (pausing when the network
        // becomes metered), instead of only checking once when a download is enqueued.
        scope.launch {
            settingsRepository.settings.collect { settings ->
                downloadManager.requirements = Requirements.Builder()
                    .setRequiredNetworkType(
                        if (settings.allowMeteredDownloads) {
                            Requirements.NETWORK_TYPE_ANY
                        } else {
                            Requirements.NETWORK_TYPE_UNMETERED
                        },
                    )
                    .build()
            }
        }
        downloadManager.resumeDownloads()
        refresh()
    }

    fun refresh() {
        scope.launch {
            // A failed index read keeps the previous states; it must not look like
            // "no downloads" to the UI.
            val downloads = readIndex() ?: return@launch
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
        // No one-shot network check: DownloadManager requirements queue the download until
        // an allowed (by default unmetered) network is available.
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
        // If the index cannot be read, do nothing: treating failure as an empty index
        // would delete every Room download record.
        val downloads = readIndex() ?: return
        val indexIds = downloads.map { it.request.id }.toSet()
        val dao = database.downloadRecordDao()

        dao.getAll().filter { it.episodeId !in indexIds }.forEach { dao.deleteById(it.episodeId) }

        for (download in downloads) {
            // Check the episode first: upserting a record for a deleted episode violates
            // the foreign key and would abort reconciliation before the orphan is removed.
            if (database.episodeDao().getById(download.request.id) == null) {
                downloadManager.removeDownload(download.request.id)
                continue
            }
            if (dao.getById(download.request.id) == null) {
                dao.upsert(
                    DownloadRecordEntity(
                        episodeId = download.request.id,
                        requestedAt = download.startTimeMs,
                        lastKnownState = download.state.toStatus().name,
                    ),
                )
            }
        }
        refresh()
    }

    fun cacheUsedBytes(): Long = cache.cacheSpace

    fun deviceFreeBytes(): Long = cacheDir.usableSpace

    /** Returns null when the index cannot be read; callers must not treat that as empty. */
    private fun readIndex(): List<Download>? = runCatching {
        downloadManager.downloadIndex.getDownloads().use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(cursor.download)
                }
            }
        }
    }.getOrNull()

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

