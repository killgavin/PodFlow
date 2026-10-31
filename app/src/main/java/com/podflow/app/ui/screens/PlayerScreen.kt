package com.podflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podflow.app.R
import com.podflow.app.download.DownloadState
import com.podflow.app.download.DownloadStatus
import com.podflow.app.ui.components.CoverImage
import com.podflow.app.ui.components.EmptyState
import com.podflow.app.ui.util.Formatters
import com.podflow.app.viewmodel.PlayerViewModel

private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val episode by viewModel.episode.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.player_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            },
            actions = {
                when (downloadState?.status) {
                    DownloadStatus.COMPLETED -> IconButton(onClick = viewModel::removeCurrentDownload) {
                        Icon(
                            Icons.Default.DownloadDone,
                            contentDescription = stringResource(R.string.episode_remove_download),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> IconButton(
                        onClick = viewModel::removeCurrentDownload,
                    ) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = stringResource(R.string.episode_cancel_download),
                        )
                    }

                    else -> IconButton(onClick = viewModel::downloadCurrent) {
                        Icon(Icons.Default.Download, contentDescription = stringResource(R.string.episode_download))
                    }
                }
            },
        )

        val currentEpisode = episode
        if (playback.episodeId == null || currentEpisode == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyState(
                    title = stringResource(R.string.player_empty_title),
                    body = stringResource(R.string.player_empty_body),
                )
            }
            return@Column
        }

        val durationMs = playback.durationMs.takeIf { it > 0 }
            ?: currentEpisode.durationMs?.takeIf { it > 0 }
            ?: 0L
        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(0f) }
        val sliderValue = if (dragging) dragValue else {
            if (durationMs > 0) (playback.positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CoverImage(
                url = playback.artworkUri ?: currentEpisode.imageUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = 16.dp,
            )

            Spacer(Modifier.height(24.dp))
            Text(
                text = playback.title ?: currentEpisode.title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = playback.artist.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(20.dp))
            Slider(
                value = sliderValue,
                onValueChange = {
                    dragging = true
                    dragValue = it
                },
                onValueChangeFinished = {
                    if (durationMs > 0) {
                        viewModel.seekTo((dragValue * durationMs).toLong())
                    }
                    dragging = false
                },
                enabled = durationMs > 0,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = Formatters.clock(if (dragging && durationMs > 0) (dragValue * durationMs).toLong() else playback.positionMs),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = if (durationMs > 0) Formatters.clock(durationMs) else "--:--",
                    style = MaterialTheme.typography.labelMedium,
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                TextButton(onClick = viewModel::rewind) {
                    Text(stringResource(R.string.player_rewind, settings.seekBackSeconds))
                }
                FilledIconButton(
                    onClick = viewModel::togglePlayPause,
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.isPlaying) R.string.action_pause else R.string.action_play,
                        ),
                        modifier = Modifier.size(40.dp),
                    )
                }
                TextButton(onClick = viewModel::forward) {
                    Text(stringResource(R.string.player_forward, settings.seekForwardSeconds))
                }
            }

            Spacer(Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.player_speed),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SPEED_OPTIONS.forEach { speed ->
                    FilterChip(
                        selected = kotlin.math.abs(playback.speed - speed) < 0.01f,
                        onClick = { viewModel.setSpeed(speed) },
                        label = { Text(formatSpeed(speed)) },
                    )
                }
            }

            if (downloadState?.status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(16.dp))
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(R.string.player_downloaded)) },
                    leadingIcon = { Icon(Icons.Default.DownloadDone, contentDescription = null) },
                )
            }

            playback.errorMessage?.let { error ->
                Spacer(Modifier.height(16.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = viewModel::retry) {
                            Text(stringResource(R.string.player_error_retry))
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

private fun formatSpeed(speed: Float): String = when {
    speed == speed.toInt().toFloat() -> "${speed.toInt()}x"
    else -> "${speed}x"
}
