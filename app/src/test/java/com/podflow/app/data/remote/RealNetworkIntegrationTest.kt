package com.podflow.app.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.kxml2.io.KXmlParser

/**
 * Opt-in integration tests against the real Apple Lookup API and a real HTTPS RSS feed.
 * Run with: gradlew testDebugUnitTest --tests "*RealNetworkIntegrationTest" -Dpodflow.networkTests=true
 *
 * They are skipped by default so offline/CI runs stay deterministic; results are recorded in
 * docs/TEST_REPORT.md.
 */
class RealNetworkIntegrationTest {

    private val http = SafeHttpClient(OkHttpClient())

    @Before
    fun requireOptIn() {
        assumeTrue(
            "Set -Dpodflow.networkTests=true to run real-network tests",
            System.getProperty("podflow.networkTests") == "true",
        )
    }

    @Test
    fun `apple lookup returns a feed url for a real show`() = runBlocking {
        val feedUrl = AppleLookupClient(http, retryDelay = { kotlinx.coroutines.delay(it) })
            .lookupFeedUrl("1200361736")

        assertTrue("expected https feed, was $feedUrl", feedUrl.startsWith("https://"))
    }

    @Test
    fun `real rss feed downloads and parses`() = runBlocking {
        val result = FeedFetcher(http, RssParser(parserProvider = { KXmlParser() }))
            .fetch("https://feeds.npr.org/510289/podcast.xml")

        assertTrue(result is FeedFetchResult.Success)
        result as FeedFetchResult.Success
        assertTrue(result.feed.title.isNotBlank())
        assertTrue("expected episodes, got ${result.feed.episodes.size}", result.feed.episodes.isNotEmpty())
        assertTrue(result.feed.episodes.all { it.audioUrl.startsWith("http") })
        assertEquals("https://feeds.npr.org/510289/podcast.xml", result.finalUrl)
    }
}
