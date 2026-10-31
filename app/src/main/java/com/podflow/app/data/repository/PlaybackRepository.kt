package com.podflow.app.data.repository

import com.podflow.app.data.local.dao.EpisodeDao
import com.podflow.app.domain.Episode

/**
 * Playback state persistence. Playback progress survives feed refreshes because refreshes never
 * write these columns.
 */
class PlaybackRepository(private val episodeDao: EpisodeDao) {

    suspend fun savePosition(episodeId: String, positionMs: Long) {
        episodeDao.updatePosition(
            id = episodeId,
            positionMs = positionMs.coerceAtLeast(0),
            lastPlayedAt = System.currentTimeMillis(),
        )
    }

    suspend fun markStarted(episodeId: String) {
        episodeDao.markPlayed(episodeId, System.currentTimeMillis())
    }

    suspend fun markCompleted(episodeId: String, durationMs: Long) {
        episodeDao.markCompleted(
            id = episodeId,
            positionMs = durationMs.coerceAtLeast(0),
            lastPlayedAt = System.currentTimeMillis(),
        )
    }

    suspend fun resetPlayback(episodeId: String) {
        episodeDao.resetPlayback(episodeId)
    }

    suspend fun getEpisode(episodeId: String): Episode? = episodeDao.getById(episodeId)?.toDomain()

    suspend fun getMostRecentlyPlayed(): Episode? =
        episodeDao.getMostRecentlyPlayed()?.toDomain()
}
