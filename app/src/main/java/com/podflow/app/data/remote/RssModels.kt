package com.podflow.app.data.remote

/** Parsed RSS channel; only validated values reach the repositories. */
data class ParsedFeed(
    val title: String,
    val author: String?,
    val description: String?,
    val imageUrl: String?,
    val link: String?,
    val episodes: List<ParsedEpisode>,
    val skippedItemCount: Int,
)

/** Parsed RSS item that has a usable audio enclosure. */
data class ParsedEpisode(
    val identityKey: String,
    val guid: String?,
    val title: String,
    val description: String?,
    val audioUrl: String,
    val publishedAt: Long?,
    val durationMs: Long?,
    val imageUrl: String?,
)
