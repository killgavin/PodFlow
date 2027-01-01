package com.podflow.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.remote.AppleLookupClient
import com.podflow.app.data.remote.FakeHttpTransport
import com.podflow.app.data.remote.FeedFetcher
import com.podflow.app.data.remote.PodcastErrorKind
import com.podflow.app.data.remote.PodcastException
import com.podflow.app.data.remote.RssParser
import com.podflow.app.data.remote.TestFeeds
import com.podflow.app.data.remote.httpResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.kxml2.io.KXmlParser
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end repository tests against an in-memory Room database with a fake HTTP transport.
 * These cover subscription, de-duplication, refresh merge semantics and cascade deletion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubscriptionRepositoryTest {

    private lateinit var db: PodFlowDatabase
    private lateinit var repository: SubscriptionRepository

    private var feedBody = TestFeeds.rss(TestFeeds.item("第一集", guid = "ep-1"))
    private var feedCode = 200
    private var appleFeedUrl = "https://example.com/feed.xml"
    private var failure: PodcastException? = null
    private var finalUrlOverride: String? = null

    private val fixedNow = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PodFlowDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        val transport = FakeHttpTransport { url, _ ->
            failure?.let { throw it }
            when {
                url.startsWith("https://itunes.apple.com/lookup") -> httpResponse(
                    url,
                    body = """
                        {"resultCount":1,"results":[{"collectionId":123,"collectionType":"podcast",
                        "kind":"podcast","feedUrl":"$appleFeedUrl"}]}
                    """.trimIndent(),
                )
                feedCode != 200 -> httpResponse(url, code = feedCode)
                else -> httpResponse(url, body = feedBody, finalUrl = finalUrlOverride ?: url)
            }
        }
        val fetcher = FeedFetcher(transport, RssParser(parserProvider = { KXmlParser() }))
        val appleClient = AppleLookupClient(transport, retryDelay = {})
        repository = SubscriptionRepository(
            db = db,
            feedFetcher = fetcher,
            appleLookupClient = appleClient,
            clock = { fixedNow },
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `subscribe stores podcast episodes and aliases`() = runTest {
        val result = repository.subscribe("https://example.com/feed.xml")
        assertTrue(result is SubscriptionResult.Subscribed)
        result as SubscriptionResult.Subscribed

        assertEquals("測試節目", result.title)
        assertEquals(1, result.episodeCount)

        val podcast = db.podcastDao().getById(result.podcastId)
        assertNotNull(podcast)
        podcast!!
        assertEquals("https://example.com/feed.xml", podcast.feedUrlCanonical)
        assertEquals("測試節目", podcast.title)
        assertEquals("OK", podcast.lastFetchStatus)

        assertEquals(1, db.episodeDao().getByPodcast(podcast.id).size)
        assertTrue(
            db.aliasDao().listByPodcast(podcast.id).any { it.sourceType == SubscriptionRepository.TYPE_FEED_URL },
        )
    }

    @Test
    fun `subscribing the same feed twice keeps a single podcast`() = runTest {
        val first = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed
        val second = repository.subscribe("HTTPS://EXAMPLE.COM/feed.xml")

        assertTrue(second is SubscriptionResult.AlreadySubscribed)
        second as SubscriptionResult.AlreadySubscribed
        assertEquals(first.podcastId, second.podcastId)
        assertEquals(1, db.podcastDao().getAll().size)
        assertEquals(1, db.episodeDao().getByPodcast(first.podcastId).size)
    }

    @Test
    fun `apple url resolves through lookup and later rss url deduplicates`() = runTest {
        val apple = repository.subscribe("https://podcasts.apple.com/tw/podcast/show/id123")
        assertTrue(apple is SubscriptionResult.Subscribed)
        apple as SubscriptionResult.Subscribed

        val rss = repository.subscribe("https://example.com/feed.xml")
        assertTrue(rss is SubscriptionResult.AlreadySubscribed)
        assertEquals(apple.podcastId, (rss as SubscriptionResult.AlreadySubscribed).podcastId)

        assertNotNull(db.aliasDao().find(SubscriptionRepository.TYPE_APPLE_COLLECTION_ID, "123"))
    }

    @Test
    fun `redirecting alias does not create a duplicate subscription`() = runTest {
        val first = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed

        // C redirects to the already-subscribed B: must merge into B, not duplicate it.
        finalUrlOverride = "https://example.com/feed.xml"
        val second = repository.subscribe("https://example.com/old-feed.xml")

        assertTrue(second is SubscriptionResult.AlreadySubscribed)
        assertEquals(first.podcastId, (second as SubscriptionResult.AlreadySubscribed).podcastId)
        assertEquals(1, db.podcastDao().getAll().size)
        assertEquals(1, db.episodeDao().getByPodcast(first.podcastId).size)
    }

    @Test
    fun `known redirect target alias deduplicates`() = runTest {
        // Subscribing A lands on B, so B is recorded as a feed-url alias.
        finalUrlOverride = "https://example.com/final.xml"
        val first = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed

        val second = repository.subscribe("https://example.com/final.xml")

        assertTrue(second is SubscriptionResult.AlreadySubscribed)
        assertEquals(first.podcastId, (second as SubscriptionResult.AlreadySubscribed).podcastId)
        assertEquals(1, db.podcastDao().getAll().size)
    }

    @Test
    fun `library summary reflects stored episodes`() = runTest {
        repository.subscribe("https://example.com/feed.xml")

        val summaries = repository.observePodcasts().first()
        assertEquals(1, summaries.size)
        assertEquals(1, summaries[0].episodeCount)
        assertNotNull(summaries[0].latestPublishedAt)
    }

    @Test
    fun `304 response marks the podcast as not modified`() = runTest {
        val sub = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed
        feedCode = 304

        val result = repository.refresh(sub.podcastId)

        assertTrue(result is RefreshResult.NotModified)
        assertEquals("NOT_MODIFIED", db.podcastDao().getById(sub.podcastId)?.lastFetchStatus)
        assertEquals(1, db.episodeDao().getByPodcast(sub.podcastId).size)
    }

    @Test
    fun `refresh merges new episodes and preserves playback progress`() = runTest {
        val sub = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed
        val existing = db.episodeDao().getByPodcast(sub.podcastId).single()
        db.episodeDao().updatePosition(existing.id, 123_456L, fixedNow)

        feedBody = TestFeeds.rss(
            TestFeeds.item(
                title = "第一集（更新）",
                guid = "ep-1",
                audioUrl = "https://cdn.example.com/a.mp3",
            ) + TestFeeds.item(
                title = "第二集",
                guid = "ep-2",
                audioUrl = "https://cdn.example.com/b.mp3",
            ),
        )

        val result = repository.refresh(sub.podcastId)
        assertTrue(result is RefreshResult.Updated)
        assertEquals(1, (result as RefreshResult.Updated).newEpisodes)

        val episodes = db.episodeDao().getByPodcast(sub.podcastId)
        assertEquals(2, episodes.size)
        val updated = episodes.first { it.guid == "ep-1" }
        assertEquals("第一集（更新）", updated.title)
        assertEquals(123_456L, updated.playbackPositionMs)
        assertEquals(0L, episodes.first { it.guid == "ep-2" }.playbackPositionMs)
    }

    @Test
    fun `failed refresh keeps the subscription and records the error`() = runTest {
        val sub = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed
        feedCode = 500

        val error = runCatching { repository.refresh(sub.podcastId) }.exceptionOrNull()
        assertTrue(error is PodcastException)
        assertEquals(PodcastErrorKind.HTTP_ERROR, (error as PodcastException).kind)

        val podcast = db.podcastDao().getById(sub.podcastId)
        assertNotNull(podcast)
        assertTrue(podcast!!.lastFetchStatus.orEmpty().startsWith("ERROR:"))
        assertEquals(1, db.episodeDao().getByPodcast(sub.podcastId).size)
    }

    @Test
    fun `unsubscribe cascades episodes and aliases`() = runTest {        val sub = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed

        repository.unsubscribe(sub.podcastId)

        assertNull(db.podcastDao().getById(sub.podcastId))
        assertTrue(db.episodeDao().getByPodcast(sub.podcastId).isEmpty())
        assertTrue(db.aliasDao().listByPodcast(sub.podcastId).isEmpty())
    }

    @Test
    fun `network failure during refresh keeps existing data`() = runTest {
        val sub = repository.subscribe("https://example.com/feed.xml") as SubscriptionResult.Subscribed
        val episode = db.episodeDao().getByPodcast(sub.podcastId).single()
        db.episodeDao().updatePosition(episode.id, 42_000L, fixedNow)

        failure = PodcastException(PodcastErrorKind.NETWORK, "網路斷線")

        val error = runCatching { repository.refresh(sub.podcastId) }.exceptionOrNull()
        assertEquals(PodcastErrorKind.NETWORK, (error as PodcastException).kind)

        val stored = db.episodeDao().getByPodcast(sub.podcastId)
        assertEquals(1, stored.size)
        assertEquals(42_000L, stored[0].playbackPositionMs)
        assertEquals("測試節目", db.podcastDao().getById(sub.podcastId)?.title)
    }

    @Test
    fun `apple alias conflict never merges two podcasts`() = runTest {
        val first = repository.subscribe("https://podcasts.apple.com/tw/podcast/a/id123")
        assertTrue(first is SubscriptionResult.Subscribed)
        first as SubscriptionResult.Subscribed

        val episode = db.episodeDao().getByPodcast(first.podcastId).single()
        db.episodeDao().updatePosition(episode.id, 42_000L, fixedNow)
        val original = db.podcastDao().getById(first.podcastId)
        val aliases = db.aliasDao().listByPodcast(first.podcastId).toSet()

        // A new feed with different metadata must leave the original subscription intact.
        appleFeedUrl = "https://other.example.com/feed.xml"
        feedBody = TestFeeds.rss(TestFeeds.item("另一集", guid = "ep-2"), title = "其他節目")

        val error = runCatching {
            repository.subscribe("https://podcasts.apple.com/tw/podcast/b/id123")
        }.exceptionOrNull()

        assertTrue("Expected a feed conflict, got $error", error is PodcastException)
        assertEquals(PodcastErrorKind.FEED_CONFLICT, (error as PodcastException).kind)
        assertEquals(original, db.podcastDao().getAll().single())
        assertEquals(aliases, db.aliasDao().listByPodcast(first.podcastId).toSet())
        val stored = db.episodeDao().getByPodcast(first.podcastId).single()
        assertEquals(episode.id, stored.id)
        assertEquals(42_000L, stored.playbackPositionMs)
    }

    @Test
    fun `known apple id accepts a new feed that redirects to the original`() = runTest {
        val appleUrl = "https://podcasts.apple.com/tw/podcast/a/id123"
        val first = repository.subscribe(appleUrl) as SubscriptionResult.Subscribed
        finalUrlOverride = appleFeedUrl
        appleFeedUrl = "https://example.com/moved.xml"

        val second = repository.subscribe(appleUrl) as SubscriptionResult.AlreadySubscribed

        assertEquals(first.podcastId, second.podcastId)
        assertEquals(1, db.podcastDao().getAll().size)
        val alias = db.aliasDao().find(SubscriptionRepository.TYPE_FEED_URL, appleFeedUrl)
        assertEquals(first.podcastId, alias?.podcastId)
    }
}
