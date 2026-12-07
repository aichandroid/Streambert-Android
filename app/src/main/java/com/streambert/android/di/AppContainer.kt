package com.streambert.android.di

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.streambert.android.core.designsystem.AccentPreset
import com.streambert.android.core.network.AgeRatingProvider
import com.streambert.android.core.network.AniListApi
import com.streambert.android.core.network.AniSkipApi
import com.streambert.android.core.network.DefaultAgeRatingRepository
import com.streambert.android.core.network.OkHttpAniListClient
import com.streambert.android.core.network.OkHttpAniSkipClient
import com.streambert.android.core.network.OkHttpTmdbClient
import com.streambert.android.core.network.ResilientDns
import com.streambert.android.core.network.TmdbApi
import com.streambert.android.core.storage.BackupCoordinator
import com.streambert.android.core.storage.DataStoreUserPreferencesRepository
import com.streambert.android.core.storage.DefaultBackupCoordinator
import com.streambert.android.core.storage.DownloadStore
import com.streambert.android.core.storage.PersistentCacheStore
import com.streambert.android.core.storage.RoomDownloadStore
import com.streambert.android.core.storage.RoomPersistentCacheStore
import com.streambert.android.core.storage.RoomSavedItemsStore
import com.streambert.android.core.storage.RoomSearchHistoryStore
import com.streambert.android.core.storage.RoomWatchDataStore
import com.streambert.android.core.storage.SavedItemsStore
import com.streambert.android.core.storage.SearchHistoryStore
import com.streambert.android.core.storage.SecureKeyStore
import com.streambert.android.core.storage.SecureKeys
import com.streambert.android.core.storage.StreambertDatabase
import com.streambert.android.core.storage.TinkSecureKeyStore
import com.streambert.android.core.storage.UserPreferencesStore
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.streambertPrefsDataStore
import com.streambert.android.feature.detail.DetailViewModel
import com.streambert.android.feature.downloads.AndroidSafLocalMediaScanner
import com.streambert.android.feature.downloads.DownloadManagerHolder
import com.streambert.android.feature.downloads.DownloadRepository
import com.streambert.android.feature.downloads.DownloadsViewModel
import com.streambert.android.feature.downloads.LocalMediaScanner
import com.streambert.android.feature.downloads.Media3DownloadEngine
import com.streambert.android.feature.home.HomeViewModel
import com.streambert.android.feature.library.LibraryViewModel
import com.streambert.android.feature.player.FailoverSourceCache
import com.streambert.android.feature.player.HybridPlaybackOrchestrator
import com.streambert.android.feature.player.NextEpisodeResolver
import com.streambert.android.feature.player.PersistentFailoverSourceCache
import com.streambert.android.feature.player.PlayerLaunchArgs
import com.streambert.android.feature.player.PlayerViewModel
import com.streambert.android.feature.player.TmdbNextEpisodeResolver
import com.streambert.android.feature.player.WebViewCleanupHelper
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.player.sniff.StreamSniffer
import com.streambert.android.feature.player.sniff.WebViewStreamSniffer
import com.streambert.android.feature.player.source.DefaultExternalIdResolver
import com.streambert.android.feature.player.source.ExternalIdResolver
import com.streambert.android.feature.player.source.HiAnimeScraper
import com.streambert.android.feature.search.SearchViewModel
import com.streambert.android.feature.settings.SettingsViewModel
import com.streambert.android.feature.setup.OkHttpTmdbTokenValidator
import com.streambert.android.feature.setup.SetupViewModel
import com.streambert.android.feature.setup.TmdbTokenValidator
import com.streambert.android.feature.subtitles.DefaultSubtitleRepository
import com.streambert.android.feature.subtitles.SubtitleCatalogRepository
import com.streambert.android.work.AndroidWorkScheduler
import com.streambert.android.work.BackgroundWorkScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val resilientDns: ResilientDns by lazy {
        ResilientDns()
    }

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(resilientDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val userPreferencesRepository: UserPreferencesStore by lazy {
        DataStoreUserPreferencesRepository(appContext.streambertPrefsDataStore)
    }

    val secureKeyStore: SecureKeyStore by lazy {
        TinkSecureKeyStore(appContext)
    }

    val database: StreambertDatabase by lazy {
        StreambertDatabase.create(appContext)
    }

    val searchHistoryStore: SearchHistoryStore by lazy {
        RoomSearchHistoryStore(database.searchHistoryDao())
    }

    val persistentCacheStore: PersistentCacheStore by lazy {
        RoomPersistentCacheStore(database.apiCacheDao())
    }

    val watchDataStore: WatchDataStore by lazy {
        RoomWatchDataStore(database.watchDataDao())
    }

    val savedItemsStore: SavedItemsStore by lazy {
        RoomSavedItemsStore(database.savedItemDao())
    }

    val downloadStore: DownloadStore by lazy {
        RoomDownloadStore(database.downloadDao())
    }

    val downloadManagerHolder: DownloadManagerHolder by lazy {
        DownloadManagerHolder(
            context = appContext,
            okHttpClient = okHttpClient,
        )
    }

    val downloadRepository: DownloadRepository by lazy {
        DownloadRepository(
            downloadStore = downloadStore,
            engine = Media3DownloadEngine(appContext, downloadManagerHolder),
            sidecarDir = downloadManagerHolder.sidecarSubtitleDir,
            okHttpClient = okHttpClient,
        )
    }

    val localMediaScanner: LocalMediaScanner by lazy {
        AndroidSafLocalMediaScanner(appContext)
    }

    val ageRatingRepository: AgeRatingProvider by lazy {
        DefaultAgeRatingRepository(
            tmdbApi = tmdbApi,
            cacheStore = persistentCacheStore,
        )
    }

    val backupRepository: BackupCoordinator by lazy {
        DefaultBackupCoordinator(
            savedItemsStore = savedItemsStore,
            watchDataStore = watchDataStore,
            searchHistoryStore = searchHistoryStore,
            preferencesStore = userPreferencesRepository,
        )
    }

    val workScheduler: BackgroundWorkScheduler by lazy {
        AndroidWorkScheduler(appContext)
    }

    val tmdbTokenValidator: TmdbTokenValidator by lazy {
        OkHttpTmdbTokenValidator(okHttpClient)
    }

    val tmdbApi: TmdbApi by lazy {
        OkHttpTmdbClient(
            client = okHttpClient,
            tokenProvider = { secureKeyStore.get(SecureKeys.TMDB_API_KEY) },
            languageProvider = { userPreferencesRepository.appearance.first().tmdbLanguage },
        )
    }

    val aniListApi: AniListApi by lazy {
        OkHttpAniListClient(
            client = okHttpClient,
            cacheStore = persistentCacheStore,
        )
    }

    val externalIdResolver: ExternalIdResolver by lazy {
        DefaultExternalIdResolver(
            tmdbApi = tmdbApi,
            okHttpClient = okHttpClient,
        )
    }

    val adBlockRegistry: AdBlockRegistry by lazy {
        AdBlockRegistry()
    }

    val blockStatsTracker: BlockStatsTracker by lazy {
        BlockStatsTracker()
    }

    val hiAnimeScraper: HiAnimeScraper by lazy {
        HiAnimeScraper(
            client = okHttpClient,
            aniListApi = aniListApi,
            dnsResolver = { host -> resilientDns.lookup(host) },
        )
    }

    val failoverSourceCache: FailoverSourceCache by lazy {
        PersistentFailoverSourceCache(persistentCacheStore)
    }

    val streamSniffer: StreamSniffer by lazy {
        WebViewStreamSniffer(
            context = appContext,
            adBlockRegistry = adBlockRegistry,
            blockStatsTracker = blockStatsTracker,
        )
    }

    val hybridPlaybackOrchestrator: HybridPlaybackOrchestrator by lazy {
        HybridPlaybackOrchestrator(
            animeStreamResolver = hiAnimeScraper,
            externalIdResolver = externalIdResolver,
            streamSniffer = streamSniffer,
            failoverCache = failoverSourceCache,
        )
    }

    val aniSkipApi: AniSkipApi by lazy {
        OkHttpAniSkipClient(
            client = okHttpClient,
            cacheStore = persistentCacheStore,
        )
    }

    val subtitleRepository: SubtitleCatalogRepository by lazy {
        DefaultSubtitleRepository(
            client = okHttpClient,
            secureKeyStore = secureKeyStore,
            cacheDir = appContext.cacheDir,
        )
    }

    val nextEpisodeResolver: NextEpisodeResolver by lazy {
        TmdbNextEpisodeResolver(tmdbApi = tmdbApi)
    }

    val setupViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                SetupViewModel(
                    secureKeyStore = secureKeyStore,
                    validator = tmdbTokenValidator,
                )
            }
        }
    }

    val homeViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                HomeViewModel(
                    tmdbApi = tmdbApi,
                    watchDataStore = watchDataStore,
                    ageRatingProvider = ageRatingRepository,
                    preferencesStore = userPreferencesRepository,
                )
            }
        }
    }

    val searchViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                SearchViewModel(
                    tmdbApi = tmdbApi,
                    historyStore = searchHistoryStore,
                )
            }
        }
    }

    val libraryViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                LibraryViewModel(
                    savedItemsStore = savedItemsStore,
                    watchDataStore = watchDataStore,
                    ageRatingProvider = ageRatingRepository,
                    preferencesStore = userPreferencesRepository,
                )
            }
        }
    }

    val downloadsViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                DownloadsViewModel(
                    downloadRepository = downloadRepository,
                    localMediaScanner = localMediaScanner,
                    subtitleRepository = subtitleRepository,
                    preferencesStore = userPreferencesRepository,
                )
            }
        }
    }

    val settingsViewModelFactory: ViewModelProvider.Factory by lazy {
        viewModelFactory {
            initializer {
                SettingsViewModel(
                    preferencesStore = userPreferencesRepository,
                    secureKeyStore = secureKeyStore,
                    tmdbValidator = tmdbTokenValidator,
                    persistentCacheStore = persistentCacheStore,
                    blockStatsTracker = blockStatsTracker,
                    backupCoordinator = backupRepository,
                    workScheduler = workScheduler,
                    watchDataStore = watchDataStore,
                    savedItemsStore = savedItemsStore,
                    searchHistoryStore = searchHistoryStore,
                    downloadRepository = downloadRepository,
                    onApplyAppLocale = { langCode ->
                        AppCompatDelegate.setApplicationLocales(
                            LocaleListCompat.forLanguageTags(langCode),
                        )
                    },
                    onClearDiskCaches = {
                        withContext(Dispatchers.IO) {
                            listOf("image_cache", "subtitles", "tmdb_cache").forEach { sub ->
                                File(appContext.cacheDir, sub).deleteRecursively()
                            }
                        }
                    },
                    onClearWebViewStorage = {
                        WebViewCleanupHelper.clearSharedWebViewStorage()
                    },
                )
            }
        }
    }

    fun detailViewModelFactory(mediaType: String, tmdbId: Int): ViewModelProvider.Factory {
        return viewModelFactory {
            initializer {
                DetailViewModel(
                    mediaType = mediaType,
                    tmdbId = tmdbId,
                    tmdbApi = tmdbApi,
                    aniListApi = aniListApi,
                    cacheStore = persistentCacheStore,
                    watchDataStore = watchDataStore,
                    savedItemsStore = savedItemsStore,
                    ageRatingProvider = ageRatingRepository,
                    preferencesStore = userPreferencesRepository,
                )
            }
        }
    }

    fun playerViewModelFactory(args: PlayerLaunchArgs): ViewModelProvider.Factory {
        return viewModelFactory {
            initializer {
                PlayerViewModel(
                    args = args,
                    orchestrator = hybridPlaybackOrchestrator,
                    accentHexProvider = {
                        val accentId = userPreferencesRepository.appearance.first().accentId
                        AccentPreset.fromId(accentId).hex
                    },
                    subtitleLangProvider = {
                        val lang = userPreferencesRepository.playbackSettings.first().preferredSubtitleLang
                        lang.substringBefore('-').lowercase()
                    },
                    watchDataStore = watchDataStore,
                    aniSkipApi = aniSkipApi,
                    subtitleRepository = subtitleRepository,
                    nextEpisodeResolver = nextEpisodeResolver,
                    playbackSettingsFlow = userPreferencesRepository.playbackSettings,
                    downloadStore = downloadStore,
                    downloadRepository = downloadRepository,
                )
            }
        }
    }
}
