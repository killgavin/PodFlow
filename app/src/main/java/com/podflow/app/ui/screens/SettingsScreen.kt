package com.podflow.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.podflow.app.R
import com.podflow.app.ui.util.Formatters
import com.podflow.app.viewmodel.SettingsViewModel

private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
private val SEEK_OPTIONS = listOf(10, 15, 30, 45, 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/x-opml"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val opml = viewModel.buildOpmlExport()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(opml.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }
                if (text != null) viewModel.importOpml(text)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.settings_title)) })

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "playback") {
                SettingsSection(title = stringResource(R.string.settings_section_playback)) {
                    Text(
                        text = stringResource(R.string.settings_default_speed),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    ChipRow {
                        SPEED_OPTIONS.forEach { speed ->
                            FilterChip(
                                selected = kotlin.math.abs(settings.playbackSpeed - speed) < 0.01f,
                                onClick = { viewModel.setPlaybackSpeed(speed) },
                                label = { Text(formatSpeed(speed)) },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.settings_seek_back),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    ChipRow {
                        SEEK_OPTIONS.forEach { seconds ->
                            FilterChip(
                                selected = settings.seekBackSeconds == seconds,
                                onClick = { viewModel.setSeekBackSeconds(seconds) },
                                label = { Text(stringResource(R.string.settings_seconds, seconds)) },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.settings_seek_forward),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    ChipRow {
                        SEEK_OPTIONS.forEach { seconds ->
                            FilterChip(
                                selected = settings.seekForwardSeconds == seconds,
                                onClick = { viewModel.setSeekForwardSeconds(seconds) },
                                label = { Text(stringResource(R.string.settings_seconds, seconds)) },
                            )
                        }
                    }
                }
            }

            item(key = "download") {
                SettingsSection(title = stringResource(R.string.settings_section_download)) {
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
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = stringResource(R.string.settings_storage_used),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = Formatters.bytes(storage.cacheUsedBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = stringResource(R.string.settings_storage_free),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = Formatters.bytes(storage.deviceFreeBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "data") {
                SettingsSection(title = stringResource(R.string.settings_section_data)) {
                    Text(
                        text = stringResource(R.string.settings_opml_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = { exportLauncher.launch("podflow-subscriptions.opml") }) {
                            Text(stringResource(R.string.settings_opml_export))
                        }
                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(arrayOf("text/x-opml", "text/xml", "application/xml", "*/*"))
                            },
                        ) {
                            Text(stringResource(R.string.settings_opml_import))
                        }
                    }
                    message?.let { text ->
                        Spacer(Modifier.height(12.dp))
                        Text(text = text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item(key = "about") {
                SettingsSection(title = stringResource(R.string.settings_section_about)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = stringResource(R.string.settings_version),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = viewModel.appVersion,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    when (val state = updateState) {
                        is SettingsViewModel.UpdateState.Idle -> {
                            OutlinedButton(onClick = viewModel::checkForUpdate) {
                                Text(stringResource(R.string.settings_update_check))
                            }
                        }
                        is SettingsViewModel.UpdateState.Checking -> {
                            Text(
                                text = stringResource(R.string.settings_update_checking),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is SettingsViewModel.UpdateState.UpToDate -> {
                            Text(
                                text = stringResource(R.string.settings_update_latest),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = viewModel::checkForUpdate) {
                                Text(stringResource(R.string.settings_update_check))
                            }
                        }
                        is SettingsViewModel.UpdateState.Available -> {
                            Text(
                                text = stringResource(
                                    R.string.settings_update_available,
                                    state.info.versionName,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = viewModel::downloadUpdate) {
                                Text(stringResource(R.string.settings_update_download))
                            }
                        }
                        is SettingsViewModel.UpdateState.Downloading -> {
                            Text(
                                text = stringResource(R.string.settings_update_downloading),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        is SettingsViewModel.UpdateState.ReadyToInstall -> {
                            if (!viewModel.canInstallPackages()) {
                                Text(
                                    text = stringResource(R.string.settings_update_permission),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = if (viewModel.canInstallPackages()) {
                                        viewModel.installIntent(state.apkPath)
                                    } else {
                                        viewModel.installPermissionSettingsIntent()
                                    }
                                    context.startActivity(intent)
                                },
                            ) {
                                Text(stringResource(R.string.settings_update_install))
                            }
                        }
                        is SettingsViewModel.UpdateState.Failed -> {
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = viewModel::checkForUpdate) {
                                Text(stringResource(R.string.settings_update_check))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_privacy_title),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.settings_privacy_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

private fun formatSpeed(speed: Float): String = when {
    speed == speed.toInt().toFloat() -> "${speed.toInt()}x"
    else -> "${speed}x"
}

/** Horizontally scrollable chip row so long option lists never overflow narrow screens. */
@Composable
private fun ChipRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
