package com.podflow.app.data.repository

import androidx.room.withTransaction
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.local.entity.EpisodeEntity
import com.podflow.app.data.local.entity.PodcastEntity
import com.podflow.app.data.local.entity.PodcastSourceAliasEntity
import com.podflow.app.data.remote.AppleLookupClient
import com.podflow.app.data.remote.FeedFetchResult
import com.podflow.app.data.remote.FeedFetcher
import com.podflow.app.data.remote.FeedUrl
import com.podflow.app.data.remote.ParsedEpisode
import com.podflow.app.data.remote.PodcastErrorKind
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.data.remote.SubscriptionInput
import com.podflow.app.data.remote.SubscriptionInputResolver
import com.podflow.app.domain.DownloadedEpisode
import com.podflow.app.domain.Episode
import com.podflow.app.domain.Podcast
import com.podflow.app.domain.PodcastSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

sealed interface SubscriptionResult {
    data class Subscribed(
        val podcastId: String,
        val title: String,
        val episodeCount: Int,
        val skippedItemCount: Int = 0,
    ) : SubscriptionResult

    data class AlreadySubscribed(
        val podcastId: String,
        val title: String,
        val episodeCount: Int = 0,
        val skippedItemCount: Int = 0,
    ) : SubscriptionResult
}

sealed interface RefreshResult {
    data class Updated(
        val podcastId: String,
        val newEpisodes: Int,
        val totalEpisodes: Int = 0,
        val skippedItemCount: Int = 0,
    ) : RefreshResult
    data class NotModified(val podcastId: String) : RefreshResult
}

data class RefreshSummary(val updated: Int, val notModified: Int, val failed: Int)

/**
 * Owns subscription and feed-refresh transactions.
 *
 * All writes happen in a single Room transaction after the feed has been fetched and parsed, so a
 * network or parse failure can never leave a partial subscription behind. Existing playback
 * progress is preserved because merges only update remote metadata.
 */
class SubscriptionRepository(
    private val db: PodFlowDatabase,
    private val feedFetcher: FeedFetcher,
    private val appleLookupClient: AppleLookupClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {

    private val podcastDao = db.podcastDao()
    private val episodeDao = db.episodeDao()
    private val aliasDao = db.aliasDao()

    fun observePodcasts(): Flow<List<PodcastSummary>> =
        podcastDao.observeSummaries().map { rows -> rows.map { it.toDomain() } }

    fun observePodcast(podcastId: String): Flow<Podcast?> =
        podcastDao.observeById(podcastId).map { it?.toDomain() }

    fun observeEpisodes(podcastId: String): Flow<List<Episode>> =
        episodeDao.observeByPodcast(podcastId).map { list -> list.map { it.toDomain() } }

    suspend fun getPodcast(podcastId: String): Podcast? = podcastDao.getById(podcastId)?.toDomain()

    suspend fun getEpisode(episodeId: String): Episode? = episodeDao.getById(episodeId)?.toDomain()

    fun observeEpisode(episodeId: String): Flow<Episode?> =
        episodeDao.observeById(episodeId).map { it?.toDomain() }

    fun observeDownloadedEpisodes(): Flow<List<DownloadedEpisode>> =
        episodeDao.observeDownloadedEpisodes().map { rows ->
            rows.map { row ->
                DownloadedEpisode(
                    episode = row.episode.toDomain(),
                    podcastTitle = row.podcastTitle,
                    requestedAt = row.requestedAt,
                )
            }
        }

    suspend fun subscribe(rawInput: String): SubscriptionResult {
        val input = SubscriptionInputResolver.resolve(rawInput)
        val appleId = (input as? SubscriptionInput.Apple)?.reference?.collectionId
        val feedUrl = when (input) {
            is SubscriptionInput.Rss -> input.url
            is SubscriptionInput.Apple -> appleLookupClient.lookupFeedUrl(input.reference.collectionId)
        }
        val canonical = FeedUrl.canonicalize(feedUrl)
            ?: throw PodcastException(PodcastErrorKind.INVALID_URL, "無法辨識 Feed 網址")

        val canonicalMatch = podcastDao.getByCanonical(canonical)
        val appleAliasPodcast = appleId?.let { findPodcastByAlias(TYPE_APPLE_COLLECTION_ID, it) }
        // The entered URL may already be recorded as a redirect alias of an existing
        // subscription even when it is not that subscription's canonical URL.
        val feedAliasPodcast = findPodcastByAlias(TYPE_FEED_URL, canonical)

        val knownIds = listOfNotNull(canonicalMatch?.id, appleAliasPodcast?.id, feedAliasPodcast?.id)
        if (knownIds.distinct().size > 1) {
            throw conflict()
        }

        // Same canonical URL: the subscription already exists, only record the new alias.
        if (canonicalMatch != null) {
            db.withTransaction {
                addAliasIfFree(canonicalMatch.id, TYPE_APPLE_COLLECTION_ID, appleId)
                addAliasIfFree(canonicalMatch.id, TYPE_FEED_URL, canonical)
            }
            return SubscriptionResult.AlreadySubscribed(canonicalMatch.id, canonicalMatch.title)
        }

        // Known Apple show or known feed alias: verify through the redirect chain before merging.
        val knownPodcast = appleAliasPodcast ?: feedAliasPodcast
        if (knownPodcast != null) {
            val fetched = fetchForSubscription(feedUrl)
            val finalCanonical = FeedUrl.canonicalize(fetched.finalUrl)
            val finalOwner = finalCanonical?.let { final ->
                podcastDao.getByCanonical(final) ?: findPodcastByAlias(TYPE_FEED_URL, final)
            }
            if (finalCanonical == null || (finalOwner != null && finalOwner.id != knownPodcast.id)) {
                throw conflict()
            }
            mergeFetched(knownPodcast, fetched, appleId, canonical)
            return SubscriptionResult.AlreadySubscribed(
                knownPodcast.id,
                fetched.feed.title,
                fetched.feed.episodes.size,
                fetched.feed.skippedItemCount,
            )
        }

        // New subscription: fetch first, then write everything in one transaction.
        val fetched = fetchForSubscription(feedUrl)
        var resultPodcastId = ""
        var resultTitle = fetched.feed.title
        var insertedEpisodes = 0
        var alreadySubscribed = false

        db.withTransaction {
            // Re-check inside the transaction, including where the redirect chain landed:
            // adding C that redirects to an already-subscribed B must merge into B, not
            // create a second subscription with split playback progress.
            val finalCanonical = FeedUrl.canonicalize(fetched.finalUrl)
            val existing = podcastDao.getByCanonical(canonical)
                ?: findPodcastByAlias(TYPE_FEED_URL, canonical)
                ?: finalCanonical?.let { podcastDao.getByCanonical(it) }
                ?: finalCanonical?.let { findPodcastByAlias(TYPE_FEED_URL, it) }
            if (existing != null) {
                val appleOwner = appleId?.let { findPodcastByAlias(TYPE_APPLE_COLLECTION_ID, it) }
                if (appleOwner != null && appleOwner.id != existing.id) throw conflict()
                mergeFetchedInTransaction(existing, fetched, appleId, canonical)
                resultPodcastId = existing.id
                resultTitle = fetched.feed.title
                alreadySubscribed = true
                return@withTransaction
            }
            if (appleId != null && aliasDao.find(TYPE_APPLE_COLLECTION_ID, appleId) != null) {
                throw conflict()
            }

            val now = clock()
            val podcast = PodcastEntity(
                id = idGenerator(),
                feedUrl = feedUrl,
                feedUrlCanonical = canonical,
                title = fetched.feed.title,
                author = fetched.feed.author,
                description = fetched.feed.description,
                imageUrl = fetched.feed.imageUrl,
                subscribedAt = now,
                lastFetchedAt = now,
                lastFetchStatus = STATUS_OK,
                httpEtag = fetched.etag,
                httpLastModified = fetched.lastModified,
            )
            podcastDao.insert(podcast)
            insertAlias(podcast.id, TYPE_FEED_URL, canonical)
            addAliasIfFree(podcast.id, TYPE_APPLE_COLLECTION_ID, appleId)
            addRedirectAlias(podcast.id, fetched.finalUrl, canonical)

            insertedEpisodes = insertEpisodes(podcast.id, fetched.feed.episodes)
            resultPodcastId = podcast.id
            resultTitle = podcast.title
        }

        return if (alreadySubscribed) {
            SubscriptionResult.AlreadySubscribed(
                resultPodcastId,
                resultTitle,
                fetched.feed.episodes.size,
                fetched.feed.skippedItemCount,
            )
        } else {
            SubscriptionResult.Subscribed(
                resultPodcastId,
                resultTitle,
                insertedEpisodes,
                fetched.feed.skippedItemCount,
            )
        }
    }

    suspend fun refresh(podcastId: String): RefreshResult {
        val podcast = podcastDao.getById(podcastId)
            ?: throw PodcastException(PodcastErrorKind.DATABASE, "找不到訂閱資料")
        return try {
            when (val fetched = feedFetcher.fetch(podcast.feedUrl, podcast.httpEtag, podcast.httpLastModified)) {
                FeedFetchResult.NotModified -> {
                    podcastDao.updateFetchStatus(podcastId, clock(), STATUS_NOT_MODIFIED)
                    RefreshResult.NotModified(podcastId)
                }
                is FeedFetchResult.Success -> {
                    var newEpisodes = 0
                    db.withTransaction {
                        podcastDao.updateAfterFetch(
                            id = podcastId,
                            title = fetched.feed.title.ifBlank { podcast.title },
                            author = fetched.feed.author ?: podcast.author,
                            description = fetched.feed.description ?: podcast.description,
                            imageUrl = fetched.feed.imageUrl ?: podcast.imageUrl,
                            fetchedAt = clock(),
                            status = STATUS_OK,
                            etag = fetched.etag,
                            lastModified = fetched.lastModified,
                        )
                        addRedirectAlias(podcastId, fetched.finalUrl, podcast.feedUrlCanonical)
                        newEpisodes = insertEpisodes(podcastId, fetched.feed.episodes)
                    }
                    RefreshResult.Updated(
                        podcastId,
                        newEpisodes,
                        fetched.feed.episodes.size,
                        fetched.feed.skippedItemCount,
                    )
                }
            }
        } catch (e: PodcastException) {
            runCatching { podcastDao.updateFetchStatus(podcastId, clock(), "ERROR:${e.kind.name}") }
            throw e
        }
    }

    /** Refreshes all subscriptions sequentially; one failure never blocks the others. */
    suspend fun refreshAll(): RefreshSummary {
        var updated = 0
        var notModified = 0
        var failed = 0
        for (podcast in podcastDao.getAll()) {
            try {
                when (refresh(podcast.id)) {
                    is RefreshResult.Updated -> updated++
                    is RefreshResult.NotModified -> notModified++
                }
            } catch (_: Exception) {
                failed++
            }
        }
        return RefreshSummary(updated, notModified, failed)
    }

    /** Refreshes subscriptions whose last successful sync is older than the threshold. */
    suspend fun refreshStale(maxAgeMs: Long = DEFAULT_STALE_MS) {
        val now = clock()
        podcastDao.getAll()
            .filter { podcast -> podcast.lastFetchedAt?.let { now - it > maxAgeMs } ?: true }
            .forEach { podcast -> runCatching { refresh(podcast.id) } }
    }

    data class OpmlImportSummary(val subscribed: Int, val alreadySubscribed: Int, val failed: Int)

    /**
     * Imports OPML subscription URLs through the normal subscribe flow, so de-duplication
     * and validation behave exactly like manual entry. One failure never blocks the rest.
     */
    suspend fun importOpml(opmlText: String): OpmlImportSummary {
        val urls = com.podflow.app.data.remote.Opml.parseFeedUrls(opmlText)
        var subscribed = 0
        var already = 0
        var failed = 0
        for (url in urls) {
            try {
                when (subscribe(url)) {
                    is SubscriptionResult.Subscribed -> subscribed++
                    is SubscriptionResult.AlreadySubscribed -> already++
                }
            } catch (_: Exception) {
                failed++
            }
        }
        return OpmlImportSummary(subscribed, already, failed)
    }

    /** Deletes the subscription; Room cascades episodes, aliases and download records. */
    suspend fun unsubscribe(podcastId: String) {
        podcastDao.deleteById(podcastId)
    }

    private suspend fun findPodcastByAlias(type: String, value: String): PodcastEntity? =
        aliasDao.find(type, value)?.let { podcastDao.getById(it.podcastId) }

    private suspend fun mergeFetched(
        existing: PodcastEntity,
        fetched: FeedFetchResult.Success,
        appleId: String?,
        canonical: String,
    ) {
        db.withTransaction { mergeFetchedInTransaction(existing, fetched, appleId, canonical) }
    }

    /** Caller must already hold a Room transaction. */
    private suspend fun mergeFetchedInTransaction(
        existing: PodcastEntity,
        fetched: FeedFetchResult.Success,
        appleId: String?,
        canonical: String,
    ) {
        podcastDao.updateAfterFetch(
            id = existing.id,
            title = fetched.feed.title.ifBlank { existing.title },
            author = fetched.feed.author ?: existing.author,
            description = fetched.feed.description ?: existing.description,
            imageUrl = fetched.feed.imageUrl ?: existing.imageUrl,
            fetchedAt = clock(),
            status = STATUS_OK,
            etag = fetched.etag,
            lastModified = fetched.lastModified,
        )
        addAliasIfFree(existing.id, TYPE_APPLE_COLLECTION_ID, appleId)
        addAliasIfFree(existing.id, TYPE_FEED_URL, canonical)
        addRedirectAlias(existing.id, fetched.finalUrl, canonical)
        insertEpisodes(existing.id, fetched.feed.episodes)
    }

    /** All subscribed feed URLs, for OPML export. */
    suspend fun listFeedUrls(): List<Pair<String, String>> =
        podcastDao.getAll().map { it.title to it.feedUrl }

    private suspend fun fetchForSubscription(feedUrl: String): FeedFetchResult.Success {
        return when (val result = feedFetcher.fetch(feedUrl)) {
            is FeedFetchResult.Success -> result
            FeedFetchResult.NotModified ->
                throw PodcastException(PodcastErrorKind.INVALID_FEED, "來源回應 304，但本機沒有可用的訂閱資料")
        }
    }

    /** Merges parsed episodes into the database and returns the number of newly inserted rows. */
    private suspend fun insertEpisodes(podcastId: String, parsed: List<ParsedEpisode>): Int {
        val existing = episodeDao.getByPodcast(podcastId).map { it.toExistingEpisode() }
        val plan = FeedMergePlanner.plan(existing, parsed)
        plan.updates.forEach { update ->
            episodeDao.updateMetadata(
                id = update.id,
                guid = update.guid,
                title = update.title,
                description = update.description,
                audioUrl = update.audioUrl,
                publishedAt = update.publishedAt,
                durationMs = update.durationMs,
                imageUrl = update.imageUrl,
            )
        }
        if (plan.inserts.isNotEmpty()) {
            episodeDao.insertAll(plan.inserts.map { it.toEntity(podcastId) })
        }
        return plan.inserts.size
    }

    private fun ParsedEpisode.toEntity(podcastId: String): EpisodeEntity = EpisodeEntity(
        id = idGenerator(),
        podcastId = podcastId,
        identityKey = identityKey,
        guid = guid,
        title = title,
        description = description,
        audioUrl = audioUrl,
        publishedAt = publishedAt,
        durationMs = durationMs,
        imageUrl = imageUrl,
    )

    private suspend fun insertAlias(podcastId: String, type: String, value: String) {
        aliasDao.insert(
            PodcastSourceAliasEntity(
                id = idGenerator(),
                podcastId = podcastId,
                sourceType = type,
                sourceValue = value,
                createdAt = clock(),
            ),
        )
    }

    private suspend fun addAliasIfFree(podcastId: String, type: String, value: String?) {
        if (value.isNullOrBlank()) return
        val existing = aliasDao.find(type, value)
        if (existing == null) {
            insertAlias(podcastId, type, value)
        }
        // An alias owned by another podcast is never re-pointed silently.
    }

    private suspend fun addRedirectAlias(podcastId: String, finalUrl: String, requestedCanonical: String) {
        val finalCanonical = FeedUrl.canonicalize(finalUrl) ?: return
        if (finalCanonical != requestedCanonical) {
            addAliasIfFree(podcastId, TYPE_FEED_URL, finalCanonical)
        }
    }

    private fun conflict() = PodcastException(
        PodcastErrorKind.FEED_CONFLICT,
        "此來源對應到不同的既有訂閱，為避免覆寫播放進度，未自動合併",
    )

    companion object {
        const val TYPE_APPLE_COLLECTION_ID = "APPLE_COLLECTION_ID"
        const val TYPE_FEED_URL = "FEED_URL"
        const val STATUS_OK = "OK"
        const val STATUS_NOT_MODIFIED = "NOT_MODIFIED"
        const val DEFAULT_STALE_MS = 30L * 60L * 1000L
    }
}
