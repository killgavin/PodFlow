package com.podflow.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.podflow.app.data.local.entity.EpisodeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeDao {

    @Query(
        """
        SELECT * FROM episodes
        WHERE podcast_id = :podcastId
        ORDER BY published_at DESC, title COLLATE NOCASE ASC
        """,
    )
    fun observeByPodcast(podcastId: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE podcast_id = :podcastId")
    suspend fun getByPodcast(podcastId: String): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun getById(id: String): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE id = :id")
    fun observeById(id: String): Flow<EpisodeEntity?>

    @Query(
        """
        SELECT e.*, p.title AS podcast_title, d.requested_at AS requested_at
        FROM episodes e
        JOIN download_records d ON d.episode_id = e.id
        JOIN podcasts p ON p.id = e.podcast_id
        ORDER BY d.requested_at DESC
        """,
    )
    fun observeDownloadedEpisodes(): Flow<List<com.podflow.app.data.local.entity.DownloadedEpisodeRow>>

    @Query("SELECT * FROM episodes WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE last_played_at IS NOT NULL ORDER BY last_played_at DESC LIMIT 1")
    suspend fun getMostRecentlyPlayed(): EpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(episodes: List<EpisodeEntity>)

    @Query(
        """
        UPDATE episodes
        SET title = :title,
            description = :description,
            audio_url = :audioUrl,
            published_at = :publishedAt,
            duration_ms = :durationMs,
            image_url = :imageUrl,
            guid = :guid
        WHERE id = :id
        """,
    )
    suspend fun updateMetadata(
        id: String,
        guid: String?,
        title: String,
        description: String?,
        audioUrl: String,
        publishedAt: Long?,
        durationMs: Long?,
        imageUrl: String?,
    )

    /** Saves the resume position without changing the completed flag. */
    @Query(
        """
        UPDATE episodes
        SET playback_position_ms = :positionMs,
            last_played_at = :lastPlayedAt
        WHERE id = :id
        """,
    )
    suspend fun updatePosition(id: String, positionMs: Long, lastPlayedAt: Long)

    @Query(
        """
        UPDATE episodes
        SET playback_position_ms = :positionMs,
            completed = 1,
            last_played_at = :lastPlayedAt
        WHERE id = :id
        """,
    )
    suspend fun markCompleted(id: String, positionMs: Long, lastPlayedAt: Long)

    @Query("UPDATE episodes SET completed = 0, playback_position_ms = 0 WHERE id = :id")
    suspend fun resetPlayback(id: String)

    @Query("UPDATE episodes SET last_played_at = :playedAt WHERE id = :id")
    suspend fun markPlayed(id: String, playedAt: Long)

    @Query("DELETE FROM episodes WHERE podcast_id = :podcastId")
    suspend fun deleteByPodcast(podcastId: String)
}
