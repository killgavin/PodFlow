package com.podflow.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.podflow.app.data.repository.SettingsRepository
import com.podflow.app.domain.Episode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val connected: Boolean = false,
    val episodeId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    val errorMessage: String? = null,
)

/**
 * Single MediaController connection for the whole app. The Compose UI only talks to this class,
 * never to ExoPlayer/MediaSession directly (ARCHITECTURE.md).
 */
class PlaybackConnection(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var ticker: Job? = null
    private var pendingEpisode: Episode? = null
    private var pendingPodcastTitle: String? = null

    // Latest configured default speed, kept current so starting an episode can apply it
    // synchronously instead of waiting on DataStore.
    @Volatile
    private var defaultSpeed: Float = 1f

    init {
        scope.launch {
            settingsRepository.settings.collect { defaultSpeed = it.playbackSpeed }
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = updateState()

        override fun onPlaybackStateChanged(playbackState: Int) = updateState()

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = updateState()

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(errorMessage = friendlyError(error)) }
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val built = future.get()
                    controller = built
                    built.addListener(listener)
                    _state.update { it.copy(connected = true, speed = built.playbackParameters.speed) }
                    startTicker()
                    pendingEpisode?.let { episode ->
                        pendingEpisode = null
                        playEpisode(episode, pendingPodcastTitle.orEmpty())
                        pendingPodcastTitle = null
                    }
                } catch (_: Exception) {
                    _state.update {
                        it.copy(connected = false, errorMessage = "無法連線到播放服務，請重新開啟 App")
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun playEpisode(episode: Episode, podcastTitle: String) {
        val active = controller
        if (active == null) {
            pendingEpisode = episode
            pendingPodcastTitle = podcastTitle
            connect()
            return
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(episode.title)
            .setArtist(podcastTitle)
            .setIsBrowsable(false)
            .setIsPlayable(true)
        episode.imageUrl?.let { url ->
            runCatching { metadataBuilder.setArtworkUri(Uri.parse(url)) }
        }

        val item = MediaItem.Builder()
            .setMediaId(episode.id)
            .setUri(episode.audioUrl)
            .setCustomCacheKey(episode.id)
            .setMediaMetadata(metadataBuilder.build())
            .build()

        active.setMediaItem(item, startPositionFor(episode))
        active.setPlaybackSpeed(defaultSpeed)
        active.prepare()
        active.play()
        updateState()
    }

    fun togglePlayPause() {
        val active = controller ?: return
        when {
            active.playbackState == Player.STATE_IDLE -> {
                active.prepare()
                active.play()
            }
            active.isPlaying -> active.pause()
            else -> active.play()
        }
        updateState()
    }

    fun seekTo(positionMs: Long) {
        val active = controller ?: return
        active.seekTo(positionMs.coerceAtLeast(0))
        updateState()
    }

    fun seekBy(deltaMs: Long) {
        val active = controller ?: return
        val duration = active.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        active.seekTo((active.currentPosition + deltaMs).coerceIn(0, duration))
        updateState()
    }

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        ticker?.cancel()
        ticker = null
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                updateState()
                delay(500)
            }
        }
    }

    private fun updateState() {
        val active = controller ?: return
        val item = active.currentMediaItem
        _state.update { current ->
            current.copy(
                connected = true,
                episodeId = item?.mediaId,
                title = item?.mediaMetadata?.title?.toString(),
                artist = item?.mediaMetadata?.artist?.toString(),
                artworkUri = item?.mediaMetadata?.artworkUri?.toString(),
                isPlaying = active.isPlaying,
                isBuffering = active.playbackState == Player.STATE_BUFFERING,
                positionMs = active.currentPosition.coerceAtLeast(0),
                durationMs = active.duration.takeIf { it > 0 } ?: 0,
                speed = active.playbackParameters.speed,
            )
        }
    }

    /**
     * Near-the-end positions restart from 0 so the listener does not open the player at the very
     * end of an episode (SDD 15.2).
     */
    private fun startPositionFor(episode: Episode): Long {
        val duration = episode.durationMs ?: 0
        val nearEnd = duration > 0 && episode.playbackPositionMs >= duration - 5_000
        return if (episode.completed || nearEnd) 0L else episode.playbackPositionMs.coerceAtLeast(0)
    }

    private fun friendlyError(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "音訊來源無法存取（HTTP 錯誤），請稍後再試"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        -> "網路連線失敗，請檢查網路後重試"
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "找不到音訊檔案，可能已失效"
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        -> "音訊格式無法播放"
        else -> "播放失敗，請稍後重試"
    }
}
