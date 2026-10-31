package com.podflow.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.podflow.app.data.local.entity.PodcastEntity
import com.podflow.app.data.local.entity.PodcastSummaryRow
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {

    @Query(
        """
        SELECT p.*,
               (SELECT COUNT(*) FROM episodes e WHERE e.podcast_id = p.id) AS episode_count,
               (SELECT MAX(e.published_at) FROM episodes e WHERE e.podcast_id = p.id) AS latest_published_at
        FROM podcasts p
        ORDER BY p.title COLLATE NOCASE ASC
        """,
    )
    fun observeSummaries(): Flow<List<PodcastSummaryRow>>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    fun observeById(id: String): Flow<PodcastEntity?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun getById(id: String): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE feed_url_canonical = :canonical LIMIT 1")
    suspend fun getByCanonical(canonical: String): PodcastEntity?

    @Query("SELECT * FROM podcasts")
    suspend fun getAll(): List<PodcastEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(podcast: PodcastEntity)

    @Update
    suspend fun update(podcast: PodcastEntity)

    @Query("DELETE FROM podcasts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query(
        """
        UPDATE podcasts
        SET title = :title,
            author = :author,
            description = :description,
            image_url = :imageUrl,
            last_fetched_at = :fetchedAt,
            last_fetch_status = :status,
            http_etag = :etag,
            http_last_modified = :lastModified
        WHERE id = :id
        """,
    )
    suspend fun updateAfterFetch(
        id: String,
        title: String,
        author: String?,
        description: String?,
        imageUrl: String?,
        fetchedAt: Long,
        status: String,
        etag: String?,
        lastModified: String?,
    )

    @Query(
        """
        UPDATE podcasts
        SET last_fetched_at = :fetchedAt, last_fetch_status = :status
        WHERE id = :id
        """,
    )
    suspend fun updateFetchStatus(id: String, fetchedAt: Long, status: String)
}
