package com.podflow.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.podflow.app.data.local.entity.DownloadRecordEntity
import com.podflow.app.data.local.entity.PodcastSourceAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastSourceAliasDao {

    @Query("SELECT * FROM podcast_source_aliases WHERE source_type = :type AND source_value = :value LIMIT 1")
    suspend fun find(type: String, value: String): PodcastSourceAliasEntity?

    @Query("SELECT * FROM podcast_source_aliases WHERE podcast_id = :podcastId")
    suspend fun listByPodcast(podcastId: String): List<PodcastSourceAliasEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(alias: PodcastSourceAliasEntity)

    @Query("DELETE FROM podcast_source_aliases WHERE podcast_id = :podcastId")
    suspend fun deleteByPodcast(podcastId: String)
}

@Dao
interface DownloadRecordDao {

    @Query("SELECT * FROM download_records")
    suspend fun getAll(): List<DownloadRecordEntity>

    @Query("SELECT * FROM download_records WHERE episode_id = :episodeId")
    suspend fun getById(episodeId: String): DownloadRecordEntity?

    @Query("SELECT episode_id FROM download_records")
    fun observeEpisodeIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: DownloadRecordEntity)

    @Query("DELETE FROM download_records WHERE episode_id = :episodeId")
    suspend fun deleteById(episodeId: String)

    @Query(
        """
        DELETE FROM download_records
        WHERE episode_id IN (SELECT id FROM episodes WHERE podcast_id = :podcastId)
        """,
    )
    suspend fun deleteByPodcast(podcastId: String)
}
