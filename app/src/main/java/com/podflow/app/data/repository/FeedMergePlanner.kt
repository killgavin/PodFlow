package com.podflow.app.data.repository

import com.podflow.app.data.remote.ParsedEpisode

/** Snapshot of an episode already stored locally, used for merge planning. */
data class ExistingEpisode(
    val id: String,
    val identityKey: String,
    val guid: String?,
    val title: String,
    val description: String?,
    val audioUrl: String,
    val publishedAt: Long?,
    val durationMs: Long?,
    val imageUrl: String?,
)

data class EpisodeMetadataUpdate(
    val id: String,
    val guid: String?,
    val title: String,
    val description: String?,
    val audioUrl: String,
    val publishedAt: Long?,
    val durationMs: Long?,
    val imageUrl: String?,
)

data class MergePlan(
    val inserts: List<ParsedEpisode>,
    val updates: List<EpisodeMetadataUpdate>,
)

/**
 * Pure merge planner for RSS refreshes.
 *
 * Only remote metadata is updated; playback position, completed flag and last-played timestamp
 * belong to the user and are never part of this plan. Episodes are matched by the feed-scoped
 * identity key, so GUID changes create a new row instead of overwriting progress.
 */
object FeedMergePlanner {

    fun plan(existing: List<ExistingEpisode>, parsed: List<ParsedEpisode>): MergePlan {
        val byIdentity = existing.associateBy { it.identityKey }
        val plannedKeys = mutableSetOf<String>()
        val inserts = mutableListOf<ParsedEpisode>()
        val updates = mutableListOf<EpisodeMetadataUpdate>()

        for (episode in parsed) {
            if (!plannedKeys.add(episode.identityKey)) continue
            val current = byIdentity[episode.identityKey]
            if (current == null) {
                inserts.add(episode)
                continue
            }
            if (metadataChanged(current, episode)) {
                updates.add(
                    EpisodeMetadataUpdate(
                        id = current.id,
                        guid = episode.guid,
                        title = episode.title,
                        description = episode.description,
                        audioUrl = episode.audioUrl,
                        publishedAt = episode.publishedAt,
                        durationMs = episode.durationMs,
                        imageUrl = episode.imageUrl,
                    ),
                )
            }
        }
        return MergePlan(inserts = inserts, updates = updates)
    }

    private fun metadataChanged(existing: ExistingEpisode, parsed: ParsedEpisode): Boolean =
        existing.guid != parsed.guid ||
            existing.title != parsed.title ||
            existing.description != parsed.description ||
            existing.audioUrl != parsed.audioUrl ||
            existing.publishedAt != parsed.publishedAt ||
            existing.durationMs != parsed.durationMs ||
            existing.imageUrl != parsed.imageUrl
}
