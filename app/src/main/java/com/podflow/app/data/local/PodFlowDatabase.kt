package com.podflow.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.podflow.app.data.local.dao.DownloadRecordDao
import com.podflow.app.data.local.dao.EpisodeDao
import com.podflow.app.data.local.dao.PodcastDao
import com.podflow.app.data.local.dao.PodcastSourceAliasDao
import com.podflow.app.data.local.entity.DownloadRecordEntity
import com.podflow.app.data.local.entity.EpisodeEntity
import com.podflow.app.data.local.entity.PodcastEntity
import com.podflow.app.data.local.entity.PodcastSourceAliasEntity

/**
 * Room database, schema version 1.
 *
 * Version 1 already contains the Apple/RSS source alias table (the app has never been released),
 * so no fictional v1 -> v2 migration is needed. Future schema changes require a real Migration
 * and a migration test; destructive migration fallback stays disabled.
 */
@Database(
    entities = [
        PodcastEntity::class,
        EpisodeEntity::class,
        DownloadRecordEntity::class,
        PodcastSourceAliasEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PodFlowDatabase : RoomDatabase() {

    abstract fun podcastDao(): PodcastDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun aliasDao(): PodcastSourceAliasDao
    abstract fun downloadRecordDao(): DownloadRecordDao

    companion object {
        const val NAME = "podflow.db"

        fun create(context: Context): PodFlowDatabase =
            Room.databaseBuilder(context.applicationContext, PodFlowDatabase::class.java, NAME)
                .build()
    }
}
