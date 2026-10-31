package com.podflow.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podflow.app.R
import com.podflow.app.domain.Episode
import com.podflow.app.domain.Podcast
import com.podflow.app.download.DownloadState
import com.podflow.app.download.DownloadStatus
import com.podflow.app.playback.PlaybackUiState
import com.podflow.app.ui.components.CoverImage
import com.podflow.app.ui.components.EmptyState
import com.podflow.app.ui.util.Formatters
import com.podflow.app.viewmodel.PodcastDetailViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PodcastDetailScreen(
    viewModel: PodcastDetailViewModel,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val refreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var menuOpen by remember { mutableStateOf(false) }
    var confirmUnsubscribe by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = podcast?.title ?: stringResource(R.string.podcast_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            },
            actions = {
                if (refreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(22.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_refresh))
                    }
                }
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.podcast_unsubscribe)) },
                        onClick = {
                            menuOpen = false
                            confirmUnsubscribe = true
                        },
                    )
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "header") {
                val current = podcast
                if (current != null) {
                    PodcastHeader(podcast = current, episodeCount = episodes.size)
                    HorizontalDivider()
                }
            }
            if (episodes.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = stringResource(R.string.podcast_empty_episodes),
                        body = stringResource(R.string.library_empty_body),
                    )
                }
            } else {
                items(episodes, key = { it.id }) { episode ->
                    EpisodeRow(
                        episode = episode,
                        downloadState = downloads[episode.id],
                        playback = playback,
                        onPlay = { viewModel.play(episode) },
                        onDownload = { viewModel.download(episode) },
                        onRemoveDownload = { viewModel.removeDownload(episode.id) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }

    if (confirmUnsubscribe) {
        AlertDialog(
            onDismissRequest = { confirmUnsubscribe = false },
            title = { Text(stringResource(R.string.podcast_unsubscribe_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.podcast_unsubscribe_body,
                        podcast?.title.orEmpty(),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUnsubscribe = false
                        viewModel.unsubscribe(onFinished = onBack)
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnsubscribe = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun PodcastHeader(podcast: Podcast, episodeCount: Int) {
    Column(modifier = Modifier.padding(16.dp)) {
        Row {
            CoverImage(
                url = podcast.imageUrl,
                modifier = Modifier.size(96.dp),
                cornerRadius = 12.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = podcast.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val author = podcast.author
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.podcast_episode_count, episodeCount),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.podcast_updated_at, Formatters.relative(podcast.lastFetchedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = podcast.description?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.podcast_no_description),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EpisodeRow(
    episode: Episode,
    downloadState: DownloadState?,
    playback: PlaybackUiState,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
) {
    val isCurrent = playback.episodeId == episode.id

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Formatters.date(episode.publishedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val duration = Formatters.duration(episode.durationMs)
                if (duration.isNotEmpty()) {
                    Text(
                        text = " · $duration",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    episode.completed -> {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(14.dp),
                        )
                        Text(
                            text = " ${stringResource(R.string.episode_completed)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    episode.playbackPositionMs > 0 -> {
                        Text(
                            text = " · " + stringResource(
                                R.string.episode_progress,
                                Formatters.clock(episode.playbackPositionMs),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (downloadState?.status == DownloadStatus.DOWNLOADING || downloadState?.status == DownloadStatus.QUEUED) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { downloadState.percent / 100f },
                    modifier = Modifier.fillMaxWidth(0.7f),
                )
            }
        }

        DownloadActionButton(
            state = downloadState,
            onDownload = onDownload,
            onRemove = onRemoveDownload,
        )

        IconButton(onClick = onPlay) {
            Icon(
                imageVector = if (isCurrent && playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(
                    if (isCurrent && playback.isPlaying) R.string.action_pause else R.string.action_play,
                ),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun DownloadActionButton(
    state: DownloadState?,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    when (state?.status) {
        null -> IconButton(onClick = onDownload) {
            Icon(Icons.Default.Download, contentDescription = stringResource(R.string.episode_download))
        }

        DownloadStatus.COMPLETED -> IconButton(onClick = onRemove) {
            Icon(
                Icons.Default.DownloadDone,
                contentDescription = stringResource(R.string.episode_remove_download),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.RESTARTING ->
            IconButton(onClick = onRemove) {
                CircularProgressIndicator(
                    progress = { state.percent / 100f },
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                )
            }

        DownloadStatus.FAILED, DownloadStatus.STOPPED -> IconButton(onClick = onDownload) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = stringResource(R.string.episode_retry_download),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        DownloadStatus.REMOVING -> IconButton(onClick = {}, enabled = false) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        }
    }
}
