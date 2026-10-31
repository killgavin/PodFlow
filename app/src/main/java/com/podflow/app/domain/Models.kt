package com.podflow.app.domain

/**
 * Domain models used by repositories and UI. They are deliberately simple immutable data
 * holders: the database entities stay inside `data.local` so schema changes do not leak into UI.
 */

data class Podcast(
    val id: String,
    val feedUrl: String,
    val title: String,
    val author: String?,
    val description: String?,
    val imageUrl: String?,
    val subscribedAt: Long,
    val lastFetchedAt: Long?,
    val lastFetchStatus: String?,
)

/** Podcast plus derived summary values shown on the library screen. */
data class PodcastSummary(
    val podcast: Podcast,
    val episodeCount: Int,
    val latestPublishedAt: Long?,
)

data class Episode(
    val id: String,
    val podcastId: String,
    val guid: String?,
    val title: String,
    val description: String?,
    val audioUrl: String,
    val publishedAt: Long?,
    val durationMs: Long?,
    val imageUrl: String?,
    val playbackPositionMs: Long,
    val completed: Boolean,
    val lastPlayedAt: Long?,
)

/** Settings kept in DataStore Preferences. */
data class AppSettings(
    val playbackSpeed: Float = 1.0f,
    val seekBackSeconds: Int = 15,
    val seekForwardSeconds: Int = 30,
    val allowMeteredDownloads: Boolean = false,
)

/** Episode joined with its podcast title for the downloads screen. */
data class DownloadedEpisode(
    val episode: Episode,
    val podcastTitle: String,
    val requestedAt: Long,
)
