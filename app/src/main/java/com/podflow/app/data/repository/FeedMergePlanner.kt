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
 * identity key first. A parsed episode with no key match may still match an unclaimed existing
 * row with the same GUID, audio URL and publication date: that covers rows stored before
 * duplicate GUIDs stopped receiving the plain GUID key, so their progress stays attached to
 * the same episode even when the feed order reverses. Anything else is a new row.
 */
object FeedMergePlanner {

    fun plan(existing: List<ExistingEpisode>, parsed: List<ParsedEpisode>): MergePlan {
        val byIdentity = existing.associateBy { it.identityKey }
        val plannedKeys = mutableSetOf<String>()
        val inserts = mutableListOf<ParsedEpisode>()
        val updates = mutableListOf<EpisodeMetadataUpdate>()

        val claimedIds = mutableSetOf<String>()
        for (episode in parsed) {
            if (!plannedKeys.add(episode.identityKey)) continue
            val current = byIdentity[episode.identityKey]?.takeIf { claimedIds.add(it.id) }
                ?: existing.firstOrNull { candidate ->
                    candidate.id !in claimedIds &&
                        candidate.guid != null && candidate.guid == episode.guid &&
                        candidate.audioUrl == episode.audioUrl &&
                        candidate.publishedAt == episode.publishedAt
                }?.also { claimedIds.add(it.id) }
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
