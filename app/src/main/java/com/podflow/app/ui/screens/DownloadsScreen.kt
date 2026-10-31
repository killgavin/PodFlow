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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podflow.app.R
import com.podflow.app.domain.DownloadedEpisode
import com.podflow.app.download.DownloadState
import com.podflow.app.download.DownloadStatus
import com.podflow.app.playback.PlaybackUiState
import com.podflow.app.ui.components.EmptyState
import com.podflow.app.ui.util.Formatters
import com.podflow.app.viewmodel.DownloadsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.downloads_title)) })

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "storage") {
                Card(modifier = Modifier.padding(16.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(
                                R.string.downloads_storage,
                                Formatters.bytes(storage.cacheUsedBytes),
                                Formatters.bytes(storage.deviceFreeBytes),
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.downloads_allow_metered),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = stringResource(R.string.downloads_allow_metered_body),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.allowMeteredDownloads,
                                onCheckedChange = viewModel::setAllowMeteredDownloads,
                            )
                        }
                    }
                }
                HorizontalDivider()
            }

            if (items.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = stringResource(R.string.downloads_empty_title),
                        body = stringResource(R.string.downloads_empty_body),
                        modifier = Modifier.padding(top = 32.dp),
                    )
                }
            } else {
                items(items, key = { it.episode.id }) { item ->
                    DownloadRow(
                        item = item,
                        state = states[item.episode.id],
                        playback = playback,
                        onPlay = { viewModel.play(item.episode, item.podcastTitle) },
                        onDelete = { viewModel.remove(item.episode.id) },
                        onRetry = { viewModel.retry(item.episode) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadedEpisode,
    state: DownloadState?,
    playback: PlaybackUiState,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
) {
    val isCurrent = playback.episodeId == item.episode.id
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.episode.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.podcastTitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = downloadStatusText(state),
                style = MaterialTheme.typography.labelSmall,
                color = if (state?.status == DownloadStatus.FAILED) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (state != null &&
                (state.status == DownloadStatus.DOWNLOADING || state.status == DownloadStatus.QUEUED)
            ) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        when (state?.status) {
            DownloadStatus.FAILED, DownloadStatus.STOPPED -> IconButton(onClick = onRetry) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.downloads_retry),
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            else -> IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.downloads_delete))
            }
        }
        if (state?.status == DownloadStatus.COMPLETED || state == null) {
            IconButton(onClick = onPlay) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.action_play),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun downloadStatusText(state: DownloadState?): String = when (state?.status) {
    null -> stringResource(R.string.downloads_completed, "")
    DownloadStatus.QUEUED -> stringResource(R.string.downloads_pending)
    DownloadStatus.DOWNLOADING -> stringResource(R.string.downloads_downloading, state.percent.toInt())
    DownloadStatus.COMPLETED -> stringResource(
        R.string.downloads_completed,
        Formatters.bytes(state.contentLength),
    )
    DownloadStatus.FAILED -> stringResource(R.string.downloads_failed)
    DownloadStatus.STOPPED -> stringResource(R.string.downloads_stopped)
    DownloadStatus.REMOVING -> stringResource(R.string.downloads_removing)
    DownloadStatus.RESTARTING -> stringResource(R.string.downloads_restarting)
}
