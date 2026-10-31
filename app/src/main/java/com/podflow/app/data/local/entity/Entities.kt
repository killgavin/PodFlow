package com.podflow.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A subscribed podcast. `feedUrlCanonical` is the de-duplication key, while `id` stays a locally
 * generated UUID so feed URL changes never cascade into episode keys.
 */
@Entity(
    tableName = "podcasts",
    indices = [Index(value = ["feed_url_canonical"], unique = true)],
)
data class PodcastEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "feed_url") val feedUrl: String,
    @ColumnInfo(name = "feed_url_canonical") val feedUrlCanonical: String,
    val title: String,
    val author: String?,
    val description: String?,
    @ColumnInfo(name = "image_url") val imageUrl: String?,
    @ColumnInfo(name = "subscribed_at") val subscribedAt: Long,
    @ColumnInfo(name = "last_fetched_at") val lastFetchedAt: Long? = null,
    @ColumnInfo(name = "last_fetch_status") val lastFetchStatus: String? = null,
    @ColumnInfo(name = "http_etag") val httpEtag: String? = null,
    @ColumnInfo(name = "http_last_modified") val httpLastModified: String? = null,
)

/**
 * An episode belonging to a podcast. `identityKey` is the feed-scoped stable identity used to
 * match RSS items across refreshes. Playback fields are never touched by feed refreshes.
 */
@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = PodcastEntity::class,
            parentColumns = ["id"],
            childColumns = ["podcast_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["podcast_id", "identity_key"], unique = true),
        Index(value = ["podcast_id", "published_at"]),
        Index(value = ["last_played_at"]),
    ],
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "podcast_id") val podcastId: String,
    @ColumnInfo(name = "identity_key") val identityKey: String,
    val guid: String?,
    val title: String,
    val description: String?,
    @ColumnInfo(name = "audio_url") val audioUrl: String,
    @ColumnInfo(name = "published_at") val publishedAt: Long?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "image_url") val imageUrl: String?,
    @ColumnInfo(name = "playback_position_ms") val playbackPositionMs: Long = 0,
    val completed: Boolean = false,
    @ColumnInfo(name = "last_played_at") val lastPlayedAt: Long? = null,
)

/** Snapshot of a requested download; Media3 DownloadIndex remains the source of truth. */
@Entity(
    tableName = "download_records",
    foreignKeys = [
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episode_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DownloadRecordEntity(
    @PrimaryKey @ColumnInfo(name = "episode_id") val episodeId: String,
    @ColumnInfo(name = "requested_at") val requestedAt: Long,
    @ColumnInfo(name = "last_known_state") val lastKnownState: String,
)

/** Source aliases (Apple collection id / canonical feed URL) used for cross-entry de-duplication. */
@Entity(
    tableName = "podcast_source_aliases",
    foreignKeys = [
        ForeignKey(
            entity = PodcastEntity::class,
            parentColumns = ["id"],
            childColumns = ["podcast_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["source_type", "source_value"], unique = true),
        Index(value = ["podcast_id"]),
    ],
)
data class PodcastSourceAliasEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "podcast_id") val podcastId: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_value") val sourceValue: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Projection used by the library list (podcast + episode count + latest publication). */
data class PodcastSummaryRow(
    @androidx.room.Embedded val podcast: PodcastEntity,
    @ColumnInfo(name = "episode_count") val episodeCount: Int,
    @ColumnInfo(name = "latest_published_at") val latestPublishedAt: Long?,
)

/** Projection used by the downloads screen (episode + owning podcast title). */
data class DownloadedEpisodeRow(
    @androidx.room.Embedded val episode: EpisodeEntity,
    @ColumnInfo(name = "podcast_title") val podcastTitle: String,
    @ColumnInfo(name = "requested_at") val requestedAt: Long,
)
