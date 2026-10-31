package com.podflow.app.data.repository

import com.podflow.app.data.local.entity.EpisodeEntity
import com.podflow.app.data.local.entity.PodcastEntity
import com.podflow.app.data.local.entity.PodcastSummaryRow
import com.podflow.app.domain.Episode
import com.podflow.app.domain.Podcast
import com.podflow.app.domain.PodcastSummary

fun PodcastEntity.toDomain(): Podcast = Podcast(
    id = id,
    feedUrl = feedUrl,
    title = title,
    author = author,
    description = description,
    imageUrl = imageUrl,
    subscribedAt = subscribedAt,
    lastFetchedAt = lastFetchedAt,
    lastFetchStatus = lastFetchStatus,
)

fun PodcastSummaryRow.toDomain(): PodcastSummary = PodcastSummary(
    podcast = podcast.toDomain(),
    episodeCount = episodeCount,
    latestPublishedAt = latestPublishedAt,
)

fun EpisodeEntity.toDomain(): Episode = Episode(
    id = id,
    podcastId = podcastId,
    guid = guid,
    title = title,
    description = description,
    audioUrl = audioUrl,
    publishedAt = publishedAt,
    durationMs = durationMs,
    imageUrl = imageUrl,
    playbackPositionMs = playbackPositionMs,
    completed = completed,
    lastPlayedAt = lastPlayedAt,
)

fun EpisodeEntity.toExistingEpisode(): ExistingEpisode = ExistingEpisode(
    id = id,
    identityKey = identityKey,
    guid = guid,
    title = title,
    description = description,
    audioUrl = audioUrl,
    publishedAt = publishedAt,
    durationMs = durationMs,
    imageUrl = imageUrl,
)
