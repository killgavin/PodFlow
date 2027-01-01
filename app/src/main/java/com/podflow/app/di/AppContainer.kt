package com.podflow.app.di

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.offline.DownloadManager
import com.podflow.app.data.local.PodFlowDatabase
import com.podflow.app.data.local.SettingsDataStore
import com.podflow.app.data.remote.AppleLookupClient
import com.podflow.app.data.remote.FeedFetcher
import com.podflow.app.data.remote.RssParser
import com.podflow.app.data.remote.SafeHttpClient
import com.podflow.app.data.repository.PlaybackRepository
import com.podflow.app.data.repository.SettingsRepository
import com.podflow.app.data.repository.SubscriptionRepository
import com.podflow.app.download.DownloadRepository
import com.podflow.app.playback.PlaybackConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Lightweight manual dependency wiring for the single-module app (no DI framework by design).
 * Instances are process-wide so the player service and download service share one cache/index.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        // Redirects are followed manually so every hop can be validated.
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    private val safeHttpClient = SafeHttpClient(okHttpClient)
    private val rssParser = RssParser()
    private val feedFetcher = FeedFetcher(safeHttpClient, rssParser)
    private val appleLookupClient = AppleLookupClient(safeHttpClient)

    val database: PodFlowDatabase = PodFlowDatabase.create(appContext)
    val settingsRepository = SettingsRepository(SettingsDataStore(appContext))
    val subscriptionRepository = SubscriptionRepository(database, feedFetcher, appleLookupClient)
    val playbackRepository = PlaybackRepository(database.episodeDao())

    private val mediaDatabaseProvider = StandaloneDatabaseProvider(appContext)
    private val mediaDirectory: File =
        File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "media")

    val mediaCache: SimpleCache = SimpleCache(mediaDirectory, NoOpCacheEvictor(), mediaDatabaseProvider)

    private val httpDataSourceFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(SafeHttpClient.DEFAULT_USER_AGENT)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(30_000)

    /** Player data source: reads through the same cache that downloads write into. */
    val playerDataSourceFactory: DataSource.Factory = CacheDataSource.Factory()
        .setCache(mediaCache)
        .setUpstreamDataSourceFactory(httpDataSourceFactory)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    private val downloadExecutor = Executors.newFixedThreadPool(3)

    val downloadManager: DownloadManager = DownloadManager(
        appContext,
        mediaDatabaseProvider,
        mediaCache,
        httpDataSourceFactory,
        downloadExecutor,
    ).apply {
        setMaxParallelDownloads(3)
        setMinRetryCount(3)
    }

    val downloadRepository = DownloadRepository(
        context = appContext,
        downloadManager = downloadManager,
        database = database,
        cache = mediaCache,
        settingsRepository = settingsRepository,
        cacheDir = mediaDirectory,
    )

    val playbackConnection = PlaybackConnection(appContext, settingsRepository)

    val updateManager = com.podflow.app.update.UpdateManager(appContext)

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialRefreshClaimed = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Ensures the "refresh stale subscriptions on app open" rule runs once per process. */
    fun claimInitialRefresh(): Boolean = initialRefreshClaimed.compareAndSet(false, true)

    /** Starts background reconciliation once per process. */
    fun start() {
        downloadRepository.start()
        appScope.launch {
            runCatching { downloadRepository.reconcile() }
        }
    }
}
