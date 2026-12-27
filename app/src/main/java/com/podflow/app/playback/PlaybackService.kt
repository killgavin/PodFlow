package com.podflow.app.playback

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.podflow.app.PodFlowApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors

/**
 * The only owner of the ExoPlayer instance and the MediaSession.
 *
 * Progress is written every 10 seconds while playing, on pause, on media item transition and when
 * the service is destroyed. Playback state is published through the MediaSession so the UI can
 * observe it via MediaController.
 */
class PlaybackService : MediaSessionService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // All progress writes run on one thread in submission order, so an older position can
    // never overwrite a newer one (or the completed flag) through IO-dispatcher reordering.
    private val saveDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val saveScope = CoroutineScope(SupervisorJob() + saveDispatcher)
    private var lastSaveJob: Job? = null
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private var periodicSaveJob: Job? = null
    private var trackedEpisodeId: String? = null
    private var trackedPositionMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        val container = (application as PodFlowApplication).container

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(container.playerDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    startPeriodicSave()
                    trackedEpisodeId?.let { id ->
                        enqueueSave { container.playbackRepository.markStarted(id) }
                    }
                } else {
                    saveTrackedPosition()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    saveCompleted()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val previousId = trackedEpisodeId
                if (previousId != null && previousId != mediaItem?.mediaId) {
                    savePosition(previousId, trackedPositionMs)
                }
                trackedEpisodeId = mediaItem?.mediaId
                // The new episode starts at its resume position, not at zero; recording 0
                // here could overwrite that resume point if the user pauses immediately.
                trackedPositionMs = player.currentPosition.coerceAtLeast(0)
            }
        })

        mediaSession = MediaSession.Builder(this, player).build()
        startPositionTracker()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveTrackedPosition()
        if (!player.isPlaying) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        saveTrackedPosition()
        scope.cancel()
        // Wait (briefly) for the final progress write instead of cancelling it away.
        runBlocking { withTimeoutOrNull(2_000) { lastSaveJob?.join() } }
        saveScope.cancel()
        saveDispatcher.close()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    /** Tracks the live position once per second; used for cheap in-memory reads on transitions. */
    private fun startPositionTracker() {
        scope.launch {
            while (isActive) {
                val mediaId = player.currentMediaItem?.mediaId
                if (mediaId != null) {
                    trackedEpisodeId = mediaId
                    trackedPositionMs = player.currentPosition.coerceAtLeast(0)
                }
                delay(1_000)
            }
        }
    }

    private fun startPeriodicSave() {
        if (periodicSaveJob?.isActive == true) return
        periodicSaveJob = scope.launch {
            while (isActive) {
                delay(10_000)
                saveTrackedPosition()
            }
        }
    }

    private fun saveTrackedPosition() {
        val episodeId = trackedEpisodeId ?: return
        // Prefer the player's live position over the once-per-second tracker snapshot.
        val position = if (player.currentMediaItem?.mediaId == episodeId) {
            player.currentPosition.coerceAtLeast(0)
        } else {
            trackedPositionMs
        }
        savePosition(episodeId, position)
    }

    private fun savePosition(episodeId: String, positionMs: Long) {
        val repository = (application as PodFlowApplication).container.playbackRepository
        enqueueSave { repository.savePosition(episodeId, positionMs) }
    }

    private fun saveCompleted() {
        val episodeId = trackedEpisodeId ?: return
        val duration = player.duration.takeIf { it > 0 } ?: trackedPositionMs
        val repository = (application as PodFlowApplication).container.playbackRepository
        enqueueSave { repository.markCompleted(episodeId, duration) }
    }

    private fun enqueueSave(block: suspend () -> Unit) {
        lastSaveJob = saveScope.launch { block() }
    }
}
