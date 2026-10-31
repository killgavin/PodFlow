package com.podflow.app.download

import android.app.Notification
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.podflow.app.PodFlowApplication
import com.podflow.app.R

/**
 * Media3 DownloadService. DownloadManager lives in AppContainer so the player service and this
 * service share exactly one SimpleCache/DownloadIndex pair.
 */
class PodFlowDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DownloadService.DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.download_channel_name,
    R.string.download_channel_description,
) {

    private val notificationHelper by lazy { DownloadNotificationHelper(this, CHANNEL_ID) }

    override fun getDownloadManager(): DownloadManager =
        (application as PodFlowApplication).container.downloadManager

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: List<Download>,
        notMetRequirements: Int,
    ): Notification = notificationHelper.buildProgressNotification(
        this,
        R.drawable.ic_notification_download,
        null,
        null,
        downloads,
        notMetRequirements,
    )

    companion object {
        const val CHANNEL_ID = "podflow_downloads"
        const val FOREGROUND_NOTIFICATION_ID = 1001
    }
}
