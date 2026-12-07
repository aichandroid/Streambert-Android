package com.streambert.android.core.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.streambert.android.core.storage.AniSkipMode

@Immutable
interface AppStrings {
    val languageCode: String
    // Common
    val back: String
    val close: String
    val cancel: String
    val delete: String
    val deleteAll: String
    val retry: String
    val untitled: String
    val seriesLabel: String
    val movieLabel: String
    val hide: String
    val show: String
    val pause: String
    val play: String
    val resume: String
    // Navigation Tabs
    val tabHome: String
    val tabSearch: String
    val tabLibrary: String
    val tabDownloads: String
    val tabSettings: String
    // Setup
    val hideToken: String
    val showToken: String
    val setupHowToTitle: String
    val setupStep1: String
    val setupStep2: String
    val setupStep3: String
    val setupMissingToken: String
    val setupInvalidToken: String
    val setupUnreachable: String
    val setupHttpError: (Int) -> String
    // Home
    val homeRecommended: String
    val homePopularMovies: String
    val homePopularTv: String
    val homeTopRated: String
    val homeContinueWatching: String
    val homeTrendingBadge: String
    val homeWatchNow: String
    val homeOfflineTitle: String
    val homeLoadFailedTitle: String
    val homeProgressEpisode: (Int, Int, Int) -> String
    val homeProgressPct: (Int) -> String
    val homeErrMissingToken: String
    val homeErrAuth: String
    val homeErrUnreachable: String
    val homeErrFallback: String
    // Search
    val searchPlaceholder: String
    val searchClearQuery: String
    val searchEmptyPrompt: String
    val searchNoResults: (String) -> String
    val searchRecent: String
    val searchClearAll: String
    val searchDeleteHistoryItem: String
    val searchErrMissingToken: String
    val searchErrAuth: String
    val searchErrOffline: String
    val searchErrFailed: String
    // Detail & Trailer
    val detailLoadFailed: String
    val detailTrailer: String
    val detailCast: String
    val detailEpisodes: String
    val detailSeason: (Int) -> String
    val detailReplay: String
    val detailResumePct: (Int) -> String
    val detailRemoveWatchlist: String
    val detailSaveWatchlist: String
    val detailAgeRestricted: String
    val detailRestrictedCert: (String) -> String
    val detailEpisodeItem: (Int, String) -> String
    val detailWatched: String
    val detailMappedSource: (Int, Int) -> String
    val detailAiringInDays: (Long) -> String
    val detailNotAiredYet: String
    val detailLoadingTrailer: String
    val detailTrailerAllFailed: String
    val detailTrailerTrying: (String) -> String
    val detailTrailerTitle: (String) -> String
    val detailOpenInBrowser: String
    val detailTvBadge: String
    val detailMovieBadge: String
    val detailSpecials: String
    val detailRuntimeMin: (Int) -> String
    val detailSeasonCount: (Int) -> String
    val detailCreators: String
    val detailDirectors: String
    val detailWriters: String
    // Library
    val libraryTitle: String
    val libraryTabWatchlist: String
    val libraryTabContinue: String
    val libraryTabHistory: String
    val librarySortManual: String
    val librarySortDate: String
    val librarySortTitle: String
    val librarySortRating: String
    val libraryClearAllHistoryTitle: String
    val libraryClearAllHistoryBody: String
    val libraryEmptyWatchlistTitle: String
    val libraryEmptyWatchlistSubtitle: String
    val libraryRestrictedSuffix: String
    val libraryRemoveBookmark: String
    val libraryEmptyContinueTitle: String
    val libraryEmptyContinueSubtitle: String
    val libraryClearHistoryCta: String
    val libraryEmptyHistoryTitle: String
    val libraryEmptyHistorySubtitle: String
    val libraryHistoryLast: (Int, Int) -> String
    val libraryRemoveHistory: String
    // Downloads
    val downloadsTitle: String
    val downloadsStorageUsed: (String) -> String
    val downloadsSearchHint: String
    val downloadsSortDate: String
    val downloadsSortName: String
    val downloadsSortSize: String
    val downloadsSortType: String
    val downloadsEmptyTitle: String
    val downloadsEmptyFilteredTitle: String
    val downloadsEmptySubtitle: String
    val downloadsLocalSection: String
    val downloadsScanFolder: String
    val downloadsPlayLocal: String
    val downloadsDeleteTitle: String
    val downloadsDeleteBody: String
    val downloadsDeleteAllTitle: String
    val downloadsDeleteAllBody: String
    val downloadsPlayOffline: String
    val downloadsSubCount: (Int) -> String
    val downloadsPausePct: (Int) -> String
    val downloadsEpisodeMeta: (Int, Int) -> String
    val downloadsDeleteDesc: String
    val downloadsStatusQueued: String
    val downloadsStatusDownloading: String
    val downloadsStatusPaused: String
    val downloadsStatusCompleted: String
    val downloadsStatusFailed: String
    val downloadsMsgDeleted: String
    val downloadsMsgAllDeleted: String
    val downloadsMsgLocalFound: (Int) -> String
    val downloadsMsgSubNotAvailable: String
    val downloadsMsgSubAdded: String
    val downloadsMsgSubSaveFailed: String
    val downloadsMsgSubDownloadFailed: String
    val downloadErrInvalidUrl: String
    val downloadErrNotFound: String
    val downloadErrSubSourceMissing: String
    val downloadFailedCode: (Int) -> String
    val downloadNotifEpisode: (String, Int, Int) -> String
    val downloadChannelName: String
    val downloadChannelDesc: String
    val alertsChannelName: String
    val alertsChannelDesc: String
    val downloadCompleteTitle: String
    val newEpisodeBody: (String) -> String
    // Settings & Adblock
    val settingsTitle: String
    val settingsDismiss: String
    val settingsApiSectionTitle: String
    val settingsTmdbTokenLabel: String
    val settingsVerifySaveTmdb: String
    val settingsSubdlKeyLabel: String
    val settingsWyzieKeyLabel: String
    val settingsSaveSubKeys: String
    val settingsTmdbLangTitle: String
    val settingsThemeLayoutTitle: String
    val settingsThemePresets: String
    val settingsAccentColors: String
    val settingsUiLanguage: String
    val settingsFontScale: (String) -> String
    val settingsCompactTitle: String
    val settingsCompactSub: String
    val settingsReduceAnimTitle: String
    val settingsReduceAnimSub: String
    val settingsHomeRowsTitle: String
    val settingsPlaybackParentalTitle: String
    val settingsDefaultSource: String
    val settingsDefaultAnimeAudio: String
    val settingsSubOption: String
    val settingsDubOption: String
    val settingsPrefSubLang: String
    val settingsAniSkipMode: String
    val settingsAniSkipOff: String
    val settingsAniSkipManual: String
    val settingsAniSkipAuto: String
    val settingsWatchedThreshold: (Int) -> String
    val settingsAutoplayNextTitle: String
    val settingsAutoplayNextSub: String
    val settingsAutoplayCountdown: (Int) -> String
    val settingsInvidiousUrlLabel: String
    val settingsApplyInvidiousUrl: String
    val settingsAgeLimitTitle: String
    val settingsRatingCountryTitle: String
    val settingsNotifBackupTitle: String
    val settingsNotifyDownloadTitle: String
    val settingsNotifyDownloadSub: String
    val settingsNotifyEpisodeTitle: String
    val settingsNotifyEpisodeSub: String
    val settingsSchedBackupTitle: String
    val settingsSchedBackupSub: String
    val settingsBackupFreqTitle: String
    val settingsBackupKeepCount: (Int) -> String
    val settingsChooseBackupFolder: String
    val settingsFolderChosen: (String) -> String
    val settingsFolderChosenGeneric: String
    val settingsBackupSectionTitle: String
    val settingsBackupSectionDesc: String
    val settingsExportJson: String
    val settingsImportJson: String
    val settingsAdblockStorageTitle: String
    val settingsTotalDownloadStorage: (String) -> String
    val settingsBlockedCount: (Int, Int) -> String
    val settingsAdblockStatsBtn: String
    val settingsClearCacheBtn: String
    val settingsResetAllBtn: String
    val settingsAboutTitle: String
    val settingsVersion: (String) -> String
    val settingsAboutDesc: String
    val settingsTmdbDisclaimer: String
    val settingsViewLicenseBtn: String
    val settingsResetDialogTitle: String
    val settingsResetDialogBody: String
    val settingsResetConfirmBtn: String
    val settingsLicenseDialogTitle: String
    val settingsLicenseDialogBody: String
    val settingsRowContinue: String
    val settingsRowRecommended: String
    val settingsRowTrendingMovies: String
    val settingsRowTrendingTv: String
    val settingsRowTopRated: String
    val settingsAgeNoLimit: String
    val settingsFreqDaily: String
    val settingsFreqWeekly: String
    val settingsFreqMonthly: String
    val settingsNotifPermHint: String
    val settingsWriteFileErr: String
    val settingsExportOk: String
    val settingsExportErr: String
    val settingsReadFileErr: String
    val settingsOpenFileErr: String
    val settingsBackupFolderSelected: String
    val settingsTmdbRemoved: String
    val settingsTmdbVerified: String
    val settingsTmdbInvalid: String
    val settingsTmdbUnreachable: String
    val settingsTmdbHttpErr: (Int) -> String
    val settingsSubKeysSaved: String
    val settingsUiLangUpdated: (String) -> String
    val settingsTmdbLangUpdated: (String) -> String
    val settingsInvidiousSaved: String
    val settingsImportOk: (Int) -> String
    val settingsImportErr: String
    val settingsCacheCleared: String
    val settingsAppReset: String
    val blockedStatsTitle: String
    val blockedStatsResetSession: String
    val blockedStatsSessionLabel: String
    val blockedStatsAllTimeLabel: String
    val blockedStatsTopDomains: String
    val blockedStatsEmptySession: String
    // Player, Sniffer, Fallback, Subtitles, Backup
    val playerErrorCode: (String) -> String
    val playerExternalInvalidUrl: String
    val playerOpenExternalTitle: String
    val playerNoStreamForExternal: String
    val playerNoExternalApp: String
    val playerSwitchingBackup: (String) -> String
    val playerSearchingHiAnime: String
    val playerLoadingEpisodes: String
    val playerFetchingStream: String
    val playerHiAnimeFallback: (String) -> String
    val playerHiAnimeFailed: String
    val playerMovieOnly: (String) -> String
    val playerSearchingImdb: String
    val playerImdbMissing: (String) -> String
    val playerSearchingKp: String
    val playerKpMissing: (String) -> String
    val playerEmbedBuildFailed: (String) -> String
    val playerFindingStreamFrom: (String) -> String
    val playerSniffTimeoutFallback: (Long) -> String
    val playerSourceFallback: (String, String) -> String
    val playerAniSkipToast: (String) -> String
    val playerSubServiceUnavailable: String
    val playerSubAttached: (String) -> String
    val playerSubDownloadFailed: String
    val playerDownloadStarted: (String) -> String
    val playerDownloadStartedWithSub: (String) -> String
    val playerDownloadStartFailed: String
    val playerAutoSkippedIntro: String
    val playerAutoSkippedOutro: String
    val playerOfflineNotFound: String
    val playerPreparingSource: (String) -> String
    val playerBrightnessPct: (Int) -> String
    val playerVolumePct: (Int) -> String
    val playerUnlockScreen: String
    val playerAniSkipChip: (String) -> String
    val playerDownloadOffline: String
    val playerExternalPlayer: String
    val playerPip: String
    val playerQuality: String
    val playerLockScreen: String
    val playerSeekBack: String
    val playerSeekForward: String
    val playerSeekBackHud: String
    val playerSeekForwardHud: String
    val playerSubOn: String
    val playerSubOff: String
    val playerSearchSub: String
    val playerWebMode: String
    val playerSourceChip: (String) -> String
    val playerBrightnessLabel: String
    val playerChooseQuality: String
    val playerPreparingStream: String
    val playerChooseSourceBtn: String
    val playerChooseSourceTitle: String
    val skipIntroBtn: String
    val skipOutroBtn: String
    val autoplayTitle: String
    val autoplayCountdown: (Int) -> String
    val autoplayEpSub: (Int, Int, String) -> String
    val autoplayPlayNow: String
    val webFallbackBanner: (String, String) -> String
    val webFallbackReload: String
    val webFallbackNativeMode: String
    val webFallbackSourceBtn: String
    val webFallbackHideControls: String
    val webFallbackShowControls: String
    val webFallbackControlsReady: String
    val snifferInitFailed: String
    val snifferCloudflareFallback: String
    val snifferPageError: String
    val subSheetTitle: String
    val subAll: String
    val subOn: String
    val subOff: String
    val subAttachedSection: String
    val subActiveBadge: String
    val subSearchOnline: String
    val subReloadSearch: String
    val subAttachBtn: String
    val subRepoInvalidTmdbId: String
    val subRepoInvalidSubdlPath: String
    val subRepoInvalidSubdlUrl: String
    val subRepoNotFoundInZip: String
    val subRepoInvalidWyzieUrl: String
    val subRepoEmptyWyzie: String
    val subRepoInvalidSubdlConfig: String
    val subRepoSubdlErr: (Int) -> String
    val subRepoInvalidSubdlResp: String
    val subRepoSubdlNoResults: String
    val subRepoSubdlSearchFailed: String
    val subRepoInvalidWyzieConfig: String
    val subRepoWyzieKeyInvalid: (Int) -> String
    val subRepoWyzieErr: (Int) -> String
    val subRepoInvalidWyzieResp: String
    val subRepoWyzieNoResults: String
    val subRepoWyzieSearchFailed: String
    val subRepoExceedsLimit: String
    val zipDecompressLimitExceeded: String
    val zipArchiveExceedsMb: (Long) -> String
    val backupInvalidJsonObj: String
    val backupInvalidDataField: String
    val backupMediaFallback: (Int) -> String
    fun aniSkipLabel(mode: AniSkipMode): String = when (mode) {
        AniSkipMode.OFF -> settingsAniSkipOff
        AniSkipMode.MANUAL -> settingsAniSkipManual
        AniSkipMode.AUTO -> settingsAniSkipAuto
    }
}

object EnglishAppStrings : AppStrings {
    override val languageCode = "en"
    override val back = "Back"
    override val close = "Close"
    override val cancel = "Cancel"
    override val delete = "Delete"
    override val deleteAll = "Delete All"
    override val retry = "Retry"
    override val untitled = "Untitled"
    override val seriesLabel = "Series"
    override val movieLabel = "Movie"
    override val hide = "Hide"
    override val show = "Show"
    override val pause = "Pause"
    override val play = "Play"
    override val resume = "Resume"
    override val tabHome = "Home"
    override val tabSearch = "Search"
    override val tabLibrary = "Library"
    override val tabDownloads = "Downloads"
    override val tabSettings = "Settings"
    override val hideToken = "Hide token"
    override val showToken = "Show token"
    override val setupHowToTitle = "How to get a free token (2 minutes)"
    override val setupStep1 = "1. Sign in or register for a free account on themoviedb.org."
    override val setupStep2 = "2. Open Settings > API and select Personal use only."
    override val setupStep3 = "3. Copy the API Read Access Token (starts with eyJ...), not the short API Key."
    override val setupMissingToken = "Please enter your TMDB API Read Access Token first."
    override val setupInvalidToken = "Invalid TMDB token (401/403). Make sure you are using the API Read Access Token."
    override val setupUnreachable = "Cannot reach TMDB servers. Please check your internet connection."
    override val setupHttpError: (Int) -> String = { code -> "TMDB returned HTTP error $code." }
    override val homeRecommended = "Recommended For You"
    override val homePopularMovies = "Popular Movies"
    override val homePopularTv = "Popular Series"
    override val homeTopRated = "Top Rated"
    override val homeContinueWatching = "Continue Watching"
    override val homeTrendingBadge = "TRENDING"
    override val homeWatchNow = "Watch"
    override val homeOfflineTitle = "You Are Offline"
    override val homeLoadFailedTitle = "Unable to Load Catalog"
    override val homeProgressEpisode: (Int, Int, Int) -> String = { s, e, p -> "S$s · E$e · $p%" }
    override val homeProgressPct: (Int) -> String = { p -> "$p% watched" }
    override val homeErrMissingToken = "TMDB token is not configured. Add it in Settings to load the catalog."
    override val homeErrAuth = "TMDB token is invalid or expired (401/403)."
    override val homeErrUnreachable = "Cannot reach TMDB servers. Please check your internet connection."
    override val homeErrFallback = "Failed to load Home."
    override val searchPlaceholder = "Search movies, series, or anime..."
    override val searchClearQuery = "Clear query"
    override val searchEmptyPrompt = "Type a title to search TMDB."
    override val searchNoResults: (String) -> String = { q -> "No results for \"$q\"" }
    override val searchRecent = "Recent Searches"
    override val searchClearAll = "Clear All"
    override val searchDeleteHistoryItem = "Delete search item"
    override val searchErrMissingToken = "TMDB token is not set."
    override val searchErrAuth = "Invalid TMDB token (401/403)."
    override val searchErrOffline = "No internet connection."
    override val searchErrFailed = "Search failed."
    override val detailLoadFailed = "Failed to load media details."
    override val detailTrailer = "Trailer"
    override val detailCast = "Cast"
    override val detailEpisodes = "Episodes"
    override val detailSeason: (Int) -> String = { n -> "Season $n" }
    override val detailReplay = "Replay"
    override val detailResumePct: (Int) -> String = { pct -> "Resume ($pct%)" }
    override val detailRemoveWatchlist = "Remove from Watchlist"
    override val detailSaveWatchlist = "Save to Watchlist"
    override val detailAgeRestricted = "Age restricted"
    override val detailRestrictedCert: (String) -> String = { cert -> "$cert (Restricted)" }
    override val detailEpisodeItem: (Int, String) -> String = { num, title -> "E$num · $title" }
    override val detailWatched = "Watched"
    override val detailMappedSource: (Int, Int) -> String = { s, e -> "Source: S${s}E$e" }
    override val detailAiringInDays: (Long) -> String = { days -> "Airs in $days days" }
    override val detailNotAiredYet = "Not aired yet"
    override val detailLoadingTrailer = "Loading trailer..."
    override val detailTrailerAllFailed = "All Invidious instances failed. Try opening in your browser."
    override val detailTrailerTrying: (String) -> String = { host -> "Trying $host..." }
    override val detailTrailerTitle: (String) -> String = { title -> "$title · Trailer" }
    override val detailOpenInBrowser = "Open in Browser"
    override val detailTvBadge = "TV SERIES"
    override val detailMovieBadge = "MOVIE"
    override val detailSpecials = "Specials"
    override val detailRuntimeMin: (Int) -> String = { min -> "$min min" }
    override val detailSeasonCount: (Int) -> String = { count -> if (count == 1) "1 Season" else "$count Seasons" }
    override val detailCreators = "Creators"
    override val detailDirectors = "Directors"
    override val detailWriters = "Writers"
    override val libraryTitle = "Library"
    override val libraryTabWatchlist = "Watchlist"
    override val libraryTabContinue = "Continue"
    override val libraryTabHistory = "History"
    override val librarySortManual = "Manual"
    override val librarySortDate = "Newest"
    override val librarySortTitle = "Title"
    override val librarySortRating = "Rating"
    override val libraryClearAllHistoryTitle = "Clear All History"
    override val libraryClearAllHistoryBody = "All your watch history will be removed from this device."
    override val libraryEmptyWatchlistTitle = "Your Watchlist is empty"
    override val libraryEmptyWatchlistSubtitle = "Tap the bookmark icon on a Detail page to save movies or series."
    override val libraryRestrictedSuffix = " · Age Restricted"
    override val libraryRemoveBookmark = "Remove bookmark"
    override val libraryEmptyContinueTitle = "Nothing to continue"
    override val libraryEmptyContinueSubtitle = "Partially watched titles will appear here so you can resume."
    override val libraryClearHistoryCta = "Clear History"
    override val libraryEmptyHistoryTitle = "Watch history is empty"
    override val libraryEmptyHistorySubtitle = "Movies and series you play will be recorded here."
    override val libraryHistoryLast: (Int, Int) -> String = { s, e -> "Last: S$s · E$e" }
    override val libraryRemoveHistory = "Remove from history"
    override val downloadsTitle = "Offline Downloads"
    override val downloadsStorageUsed: (String) -> String = { size -> "Storage used: $size" }
    override val downloadsSearchHint = "Search downloads or local files..."
    override val downloadsSortDate = "Newest"
    override val downloadsSortName = "Name"
    override val downloadsSortSize = "Size"
    override val downloadsSortType = "Type"
    override val downloadsEmptyTitle = "No offline downloads yet"
    override val downloadsEmptyFilteredTitle = "No matching downloads"
    override val downloadsEmptySubtitle = "Open a video in the player and tap Download to watch offline."
    override val downloadsLocalSection = "Local Device Videos (SAF)"
    override val downloadsScanFolder = "Scan Folder"
    override val downloadsPlayLocal = "Play local video"
    override val downloadsDeleteTitle = "Delete Download"
    override val downloadsDeleteBody = "Delete this video along with its cached segments and sidecar subtitles?"
    override val downloadsDeleteAllTitle = "Delete All Downloads"
    override val downloadsDeleteAllBody = "All offline video files and sidecar subtitles will be permanently deleted from this device."
    override val downloadsPlayOffline = "Play Offline"
    override val downloadsSubCount: (Int) -> String = { n -> "Sub ($n)" }
    override val downloadsPausePct: (Int) -> String = { pct -> "Pause ($pct%)" }
    override val downloadsEpisodeMeta: (Int, Int) -> String = { s, e -> "S$s · E$e · " }
    override val downloadsDeleteDesc = "Delete download"
    override val downloadsStatusQueued = "Queued"
    override val downloadsStatusDownloading = "Downloading"
    override val downloadsStatusPaused = "Paused"
    override val downloadsStatusCompleted = "Completed"
    override val downloadsStatusFailed = "Failed"
    override val downloadsMsgDeleted = "Download deleted."
    override val downloadsMsgAllDeleted = "All downloads have been deleted."
    override val downloadsMsgLocalFound: (Int) -> String = { count -> "Found $count local video(s)." }
    override val downloadsMsgSubNotAvailable = "Subtitle service is unavailable."
    override val downloadsMsgSubAdded = "Subtitle added to download."
    override val downloadsMsgSubSaveFailed = "Failed to save sidecar subtitle."
    override val downloadsMsgSubDownloadFailed = "Failed to download subtitle."
    override val downloadErrInvalidUrl = "Invalid stream URL for download."
    override val downloadErrNotFound = "Download record not found."
    override val downloadErrSubSourceMissing = "Source subtitle file not found."
    override val downloadFailedCode: (Int) -> String = { code -> "Download failed (code $code)" }
    override val downloadNotifEpisode: (String, Int, Int) -> String = { title, s, e -> "$title · S${s}E$e" }
    override val downloadChannelName = "Video Downloads"
    override val downloadChannelDesc = "Streambert offline video download progress"
    override val alertsChannelName = "Downloads & New Episodes"
    override val alertsChannelDesc = "Alerts when downloads complete or saved series air a new episode"
    override val downloadCompleteTitle = "Download Complete"
    override val newEpisodeBody: (String) -> String = { ep -> "New episode: $ep" }
    override val settingsTitle = "Settings"
    override val settingsDismiss = "Dismiss"
    override val settingsApiSectionTitle = "API Keys & TMDB Metadata"
    override val settingsTmdbTokenLabel = "TMDB API Read Access Token"
    override val settingsVerifySaveTmdb = "Verify & Save TMDB Token"
    override val settingsSubdlKeyLabel = "SubDL API Key (Optional)"
    override val settingsWyzieKeyLabel = "Wyzie API Key (Optional)"
    override val settingsSaveSubKeys = "Save Subtitle API Keys"
    override val settingsTmdbLangTitle = "TMDB Metadata Language (changing this clears metadata cache)"
    override val settingsThemeLayoutTitle = "Theme, Display & Home Layout"
    override val settingsThemePresets = "Theme Presets"
    override val settingsAccentColors = "Accent Colors"
    override val settingsUiLanguage = "Interface Language"
    override val settingsFontScale: (String) -> String = { scale -> "Font Scale: $scale" }
    override val settingsCompactTitle = "Compact Mode"
    override val settingsCompactSub = "Tighten card and list spacing to fit more content on screen"
    override val settingsReduceAnimTitle = "Reduce Animations"
    override val settingsReduceAnimSub = "Minimize visual transitions across screens"
    override val settingsHomeRowsTitle = "Home Rows Order & Visibility"
    override val settingsPlaybackParentalTitle = "Playback, Trailers & Parental Control"
    override val settingsDefaultSource = "Default Stream Source (non-anime)"
    override val settingsDefaultAnimeAudio = "Default Anime Audio"
    override val settingsSubOption = "Sub (Japanese + Captions)"
    override val settingsDubOption = "Dub (English)"
    override val settingsPrefSubLang = "Preferred Subtitle Language"
    override val settingsAniSkipMode = "Skip Intro / Outro Mode (AniSkip)"
    override val settingsAniSkipOff = "Off"
    override val settingsAniSkipManual = "Manual Button"
    override val settingsAniSkipAuto = "Auto Skip"
    override val settingsWatchedThreshold: (Int) -> String = { sec -> "Mark Watched Remaining Threshold: ${sec}s" }
    override val settingsAutoplayNextTitle = "Autoplay Next Episode"
    override val settingsAutoplayNextSub = "Show countdown for the next episode near the end of TV playback"
    override val settingsAutoplayCountdown: (Int) -> String = { sec -> "Autoplay Countdown Duration: ${sec}s" }
    override val settingsInvidiousUrlLabel = "Invidious Instance for Trailers"
    override val settingsApplyInvidiousUrl = "Apply Invidious URL"
    override val settingsAgeLimitTitle = "Age Limit Filter (Parental Control)"
    override val settingsRatingCountryTitle = "Age Rating Country Standard"
    override val settingsNotifBackupTitle = "Notifications & Scheduled Backup"
    override val settingsNotifyDownloadTitle = "Download Complete Notifications"
    override val settingsNotifyDownloadSub = "Notify when an offline video download finishes"
    override val settingsNotifyEpisodeTitle = "Watchlist New Episode Alerts"
    override val settingsNotifyEpisodeSub = "Check saved TV series every 12 hours for newly aired episodes"
    override val settingsSchedBackupTitle = "Automatic Scheduled Backup"
    override val settingsSchedBackupSub = "Write JSON backups to your chosen folder and prune old files"
    override val settingsBackupFreqTitle = "Backup Frequency"
    override val settingsBackupKeepCount: (Int) -> String = { count -> "Keep $count most recent backup(s)" }
    override val settingsChooseBackupFolder = "Choose Scheduled Backup Folder (SAF)"
    override val settingsFolderChosen: (String) -> String = { name -> "Folder: $name" }
    override val settingsFolderChosenGeneric = "Selected folder"
    override val settingsBackupSectionTitle = "Backup & Restore Data (JSON)"
    override val settingsBackupSectionDesc = "Export watchlist, history, watch progress, searches, and preferences as JSON compatible with Streambert Desktop (35 BACKUP_KEYS)."
    override val settingsExportJson = "Export JSON"
    override val settingsImportJson = "Import JSON"
    override val settingsAdblockStorageTitle = "Adblock, Storage & Reset"
    override val settingsTotalDownloadStorage: (String) -> String = { size -> "Total offline download storage: $size" }
    override val settingsBlockedCount: (Int, Int) -> String = { sess, total -> "Trackers/Ads blocked: $sess this session | $total all-time" }
    override val settingsAdblockStatsBtn = "Adblock Stats"
    override val settingsClearCacheBtn = "Clear Cache"
    override val settingsResetAllBtn = "Reset All Data & API Keys"
    override val settingsAboutTitle = "About & License"
    override val settingsVersion: (String) -> String = { ver -> "Streambert Android v$ver" }
    override val settingsAboutDesc = "Based on Streambert Desktop (GPL-3.0). Powered by TMDB API, AniList, AniSkip, SubDL, Wyzie, Invidious, and AndroidX Media3."
    override val settingsTmdbDisclaimer = "This product uses the TMDB API but is not endorsed or certified by TMDB."
    override val settingsViewLicenseBtn = "View GPL-3.0 License Info"
    override val settingsResetDialogTitle = "Reset App?"
    override val settingsResetDialogBody = "All API keys, Watchlist items, watch history, offline downloads, and preferences will be permanently erased."
    override val settingsResetConfirmBtn = "Reset Now"
    override val settingsLicenseDialogTitle = "GPL-3.0 License & Attribution"
    override val settingsLicenseDialogBody = "Streambert Android is released under the GNU General Public License v3.0 (GPL-3.0), following the open-source Streambert project (github.com/truelockmc/streambert).\n\nMovie and TV metadata is provided by The Movie Database (TMDB). Community subtitles are sourced via SubDL and Wyzie. Anime skip segments via AniSkip."
    override val settingsRowContinue = "Continue Watching"
    override val settingsRowRecommended = "Recommended For You"
    override val settingsRowTrendingMovies = "Trending & Popular Movies"
    override val settingsRowTrendingTv = "Trending TV Series"
    override val settingsRowTopRated = "Top Rated"
    override val settingsAgeNoLimit = "No Limit"
    override val settingsFreqDaily = "Daily"
    override val settingsFreqWeekly = "Weekly"
    override val settingsFreqMonthly = "Monthly"
    override val settingsNotifPermHint = "Preference saved. Enable notification permission in system settings to show alerts."
    override val settingsWriteFileErr = "Could not write to target file."
    override val settingsExportOk = "JSON backup exported successfully."
    override val settingsExportErr = "Failed to export JSON backup."
    override val settingsReadFileErr = "Could not read backup file."
    override val settingsOpenFileErr = "Failed to open backup file."
    override val settingsBackupFolderSelected = "Scheduled backup folder selected."
    override val settingsTmdbRemoved = "TMDB token removed."
    override val settingsTmdbVerified = "TMDB token verified and saved."
    override val settingsTmdbInvalid = "Invalid TMDB token (401/403)."
    override val settingsTmdbUnreachable = "Cannot reach TMDB servers."
    override val settingsTmdbHttpErr: (Int) -> String = { code -> "TMDB HTTP error $code." }
    override val settingsSubKeysSaved = "Subtitle API keys saved."
    override val settingsUiLangUpdated: (String) -> String = { lang -> "App interface language updated ($lang)." }
    override val settingsTmdbLangUpdated: (String) -> String = { tag -> "TMDB metadata language changed to $tag & metadata cache cleared." }
    override val settingsInvidiousSaved = "Invidious instance saved."
    override val settingsImportOk: (Int) -> String = { count -> "Backup import complete ($count data section(s) applied)." }
    override val settingsImportErr = "Failed to import backup file."
    override val settingsCacheCleared = "Metadata, image, temporary subtitle, and WebView caches cleared."
    override val settingsAppReset = "Application reset completed."
    override val blockedStatsTitle = "Adblock Statistics"
    override val blockedStatsResetSession = "Reset Session"
    override val blockedStatsSessionLabel = "This Session"
    override val blockedStatsAllTimeLabel = "All Time"
    override val blockedStatsTopDomains = "Top Blocked Domains"
    override val blockedStatsEmptySession = "No ad or tracker requests blocked in this session yet."
    override val playerErrorCode: (String) -> String = { code -> "Playback failed ($code)" }
    override val playerExternalInvalidUrl = "Invalid stream URL."
    override val playerOpenExternalTitle = "Open in External Player"
    override val playerNoStreamForExternal = "Stream URL is not ready for external player."
    override val playerNoExternalApp = "No external video player installed (MPV, VLC, or MX Player)."
    override val playerSwitchingBackup: (String) -> String = { label -> "Switching to backup source ($label)..." }
    override val playerSearchingHiAnime = "Searching HiAnime..."
    override val playerLoadingEpisodes = "Loading episode list..."
    override val playerFetchingStream = "Fetching stream..."
    override val playerHiAnimeFallback: (String) -> String = { label -> "HiAnime unavailable, switching to $label..." }
    override val playerHiAnimeFailed = "Failed to load HiAnime stream."
    override val playerMovieOnly: (String) -> String = { label -> "$label only supports movie playback." }
    override val playerSearchingImdb = "Resolving IMDb ID..."
    override val playerImdbMissing: (String) -> String = { label -> "IMDb ID not found for $label." }
    override val playerSearchingKp = "Resolving Kinopoisk ID..."
    override val playerKpMissing: (String) -> String = { label -> "Kinopoisk ID not found for $label." }
    override val playerEmbedBuildFailed: (String) -> String = { label -> "Failed to build embed URL for $label." }
    override val playerFindingStreamFrom: (String) -> String = { label -> "Finding stream from $label..." }
    override val playerSniffTimeoutFallback: (Long) -> String = { secs -> "Stream not detected within ${secs}s, switching to Web Mode." }
    override val playerSourceFallback: (String, String) -> String = { from, to -> "$from unavailable, switching to $to." }
    override val playerAniSkipToast: (String) -> String = { label -> "AniSkip: $label" }
    override val playerSubServiceUnavailable = "Subtitle service is unavailable."
    override val playerSubAttached: (String) -> String = { label -> "Subtitle attached: $label" }
    override val playerSubDownloadFailed = "Failed to download subtitle."
    override val playerDownloadStarted: (String) -> String = { title -> "Download started: $title" }
    override val playerDownloadStartedWithSub: (String) -> String = { title -> "Download started (with English subtitle): $title" }
    override val playerDownloadStartFailed = "Failed to start download."
    override val playerAutoSkippedIntro = "Skipped Intro"
    override val playerAutoSkippedOutro = "Skipped Outro"
    override val playerOfflineNotFound = "Offline download data not found."
    override val playerPreparingSource: (String) -> String = { label -> "Preparing $label..." }
    override val playerBrightnessPct: (Int) -> String = { pct -> "Brightness $pct%" }
    override val playerVolumePct: (Int) -> String = { pct -> "Volume $pct%" }
    override val playerUnlockScreen = "Unlock screen"
    override val playerAniSkipChip: (String) -> String = { label -> "Skip: $label" }
    override val playerDownloadOffline = "Download offline"
    override val playerExternalPlayer = "External Player"
    override val playerPip = "Picture in Picture"
    override val playerQuality = "Quality"
    override val playerLockScreen = "Lock screen"
    override val playerSeekBack = "Back 10s"
    override val playerSeekForward = "Forward 10s"
    override val playerSeekBackHud = "-10s"
    override val playerSeekForwardHud = "+10s"
    override val playerSubOn = "Subs On"
    override val playerSubOff = "Subs Off"
    override val playerSearchSub = "Find Subs"
    override val playerWebMode = "Web Mode"
    override val playerSourceChip: (String) -> String = { label -> "Source: $label" }
    override val playerBrightnessLabel = "Brightness"
    override val playerChooseQuality = "Select Quality"
    override val playerPreparingStream = "Preparing stream..."
    override val playerChooseSourceBtn = "Select Source"
    override val playerChooseSourceTitle = "Select Player Source"
    override val skipIntroBtn = "Skip Intro"
    override val skipOutroBtn = "Skip Outro"
    override val autoplayTitle = "Next Episode Ready"
    override val autoplayCountdown: (Int) -> String = { secs -> "Playing next episode in $secs seconds" }
    override val autoplayEpSub: (Int, Int, String) -> String = { s, e, title -> "S$s · E$e · $title" }
    override val autoplayPlayNow = "Play Now"
    override val webFallbackBanner: (String, String) -> String = { sourceLabel, tail -> "Web Mode · $sourceLabel$tail" }
    override val webFallbackReload = "Reload"
    override val webFallbackNativeMode = "Native Mode"
    override val webFallbackSourceBtn = "Source"
    override val webFallbackHideControls = "Hide controls"
    override val webFallbackShowControls = "Show controls"
    override val webFallbackControlsReady = "Controls · Stream Ready"
    override val snifferInitFailed = "Failed to initialize WebView sniffer."
    override val snifferCloudflareFallback = "Cloudflare challenge detected, switching to Web Mode."
    override val snifferPageError = "Failed to load embed page"
    override val subSheetTitle = "Subtitles"
    override val subAll = "All"
    override val subOn = "On"
    override val subOff = "Off"
    override val subAttachedSection = "Attached / Detected Tracks"
    override val subActiveBadge = "Active"
    override val subSearchOnline = "Search Online Subtitles"
    override val subReloadSearch = "Reload subtitle search"
    override val subAttachBtn = "Attach subtitle"
    override val subRepoInvalidTmdbId = "Invalid TMDB media ID."
    override val subRepoInvalidSubdlPath = "Invalid SubDL download path."
    override val subRepoInvalidSubdlUrl = "Invalid SubDL URL."
    override val subRepoNotFoundInZip = "No subtitle file found inside the SubDL ZIP archive."
    override val subRepoInvalidWyzieUrl = "Invalid Wyzie subtitle URL."
    override val subRepoEmptyWyzie = "Empty Wyzie subtitle file."
    override val subRepoInvalidSubdlConfig = "Invalid SubDL URL configuration."
    override val subRepoSubdlErr: (Int) -> String = { code -> "SubDL error $code" }
    override val subRepoInvalidSubdlResp = "Invalid SubDL response"
    override val subRepoSubdlNoResults = "SubDL: no results"
    override val subRepoSubdlSearchFailed = "Failed to search SubDL subtitles"
    override val subRepoInvalidWyzieConfig = "Invalid Wyzie URL configuration."
    override val subRepoWyzieKeyInvalid: (Int) -> String = { code -> "Invalid or expired Wyzie API key ($code)" }
    override val subRepoWyzieErr: (Int) -> String = { code -> "Wyzie error $code" }
    override val subRepoInvalidWyzieResp = "Invalid Wyzie response"
    override val subRepoWyzieNoResults = "Wyzie: no results"
    override val subRepoWyzieSearchFailed = "Failed to search Wyzie subtitles"
    override val subRepoExceedsLimit = "Subtitle download size exceeds 10 MB limit."
    override val zipDecompressLimitExceeded = "Decompressed subtitle size exceeds safety limit."
    override val zipArchiveExceedsMb: (Long) -> String = { mb -> "ZIP archive exceeds $mb MB decompression limit." }
    override val backupInvalidJsonObj = "Backup file is not a valid JSON object."
    override val backupInvalidDataField = "Invalid 'data' field in backup file."
    override val backupMediaFallback: (Int) -> String = { id -> "Media #$id" }
}

object IndonesianAppStrings : AppStrings {
    override val languageCode = "id"
    override val back = "Kembali"
    override val close = "Tutup"
    override val cancel = "Batal"
    override val delete = "Hapus"
    override val deleteAll = "Hapus Semua"
    override val retry = "Coba Lagi"
    override val untitled = "Tanpa Judul"
    override val seriesLabel = "Serial"
    override val movieLabel = "Film"
    override val hide = "Sembunyikan"
    override val show = "Tampilkan"
    override val pause = "Jeda"
    override val play = "Putar"
    override val resume = "Lanjutkan"
    override val tabHome = "Beranda"
    override val tabSearch = "Cari"
    override val tabLibrary = "Pustaka"
    override val tabDownloads = "Unduhan"
    override val tabSettings = "Setelan"
    override val hideToken = "Sembunyikan token"
    override val showToken = "Tampilkan token"
    override val setupHowToTitle = "Cara mendapatkan token gratis (2 menit)"
    override val setupStep1 = "1. Masuk atau daftar akun gratis di themoviedb.org."
    override val setupStep2 = "2. Buka Settings > API lalu pilih Personal use only."
    override val setupStep3 = "3. Salin API Read Access Token (diawali eyJ...), bukan API Key pendek."
    override val setupMissingToken = "Masukkan TMDB API Read Access Token terlebih dahulu."
    override val setupInvalidToken = "Token TMDB tidak valid (401/403). Pastikan Anda memakai API Read Access Token."
    override val setupUnreachable = "Server TMDB tidak dapat dijangkau. Periksa koneksi internet Anda."
    override val setupHttpError: (Int) -> String = { code -> "TMDB mengembalikan error HTTP $code." }
    override val homeRecommended = "Rekomendasi Untuk Anda"
    override val homePopularMovies = "Film Populer"
    override val homePopularTv = "Serial Populer"
    override val homeTopRated = "Rating Tertinggi"
    override val homeContinueWatching = "Lanjutkan Menonton"
    override val homeTrendingBadge = "SEDANG TREN"
    override val homeWatchNow = "Tonton"
    override val homeOfflineTitle = "Sedang Offline"
    override val homeLoadFailedTitle = "Tidak Dapat Memuat Katalog"
    override val homeProgressEpisode: (Int, Int, Int) -> String = { s, e, p -> "S$s · E$e · $p%" }
    override val homeProgressPct: (Int) -> String = { p -> "$p% ditonton" }
    override val homeErrMissingToken = "Token TMDB belum diatur. Tambahkan di menu Setelan untuk memuat katalog."
    override val homeErrAuth = "Token TMDB tidak valid atau kedaluwarsa (401/403)."
    override val homeErrUnreachable = "Server TMDB tidak dapat dijangkau. Periksa koneksi internet Anda."
    override val homeErrFallback = "Gagal memuat beranda."
    override val searchPlaceholder = "Cari film, serial, atau anime..."
    override val searchClearQuery = "Hapus kueri"
    override val searchEmptyPrompt = "Ketik judul untuk mencari di TMDB."
    override val searchNoResults: (String) -> String = { q -> "Tidak ada hasil untuk \"$q\"" }
    override val searchRecent = "Pencarian Terakhir"
    override val searchClearAll = "Hapus Semua"
    override val searchDeleteHistoryItem = "Hapus riwayat"
    override val searchErrMissingToken = "Token TMDB belum diatur."
    override val searchErrAuth = "Token TMDB tidak valid (401/403)."
    override val searchErrOffline = "Tidak ada koneksi internet."
    override val searchErrFailed = "Pencarian gagal."
    override val detailLoadFailed = "Gagal memuat detail media."
    override val detailTrailer = "Trailer"
    override val detailCast = "Pemeran"
    override val detailEpisodes = "Daftar Episode"
    override val detailSeason: (Int) -> String = { n -> "Season $n" }
    override val detailReplay = "Putar Ulang"
    override val detailResumePct: (Int) -> String = { pct -> "Lanjutkan ($pct%)" }
    override val detailRemoveWatchlist = "Hapus dari Watchlist"
    override val detailSaveWatchlist = "Simpan ke Watchlist"
    override val detailAgeRestricted = "Terbatas usia"
    override val detailRestrictedCert: (String) -> String = { cert -> "$cert (Dibatasi)" }
    override val detailEpisodeItem: (Int, String) -> String = { num, title -> "E$num · $title" }
    override val detailWatched = "Sudah ditonton"
    override val detailMappedSource: (Int, Int) -> String = { s, e -> "Sumber: S${s}E$e" }
    override val detailAiringInDays: (Long) -> String = { days -> "Tayang dalam $days hari" }
    override val detailNotAiredYet = "Belum tayang"
    override val detailLoadingTrailer = "Memuat trailer..."
    override val detailTrailerAllFailed = "Semua instance Invidious gagal diakses. Coba buka di browser."
    override val detailTrailerTrying: (String) -> String = { host -> "Mencoba $host..." }
    override val detailTrailerTitle: (String) -> String = { title -> "$title · Trailer" }
    override val detailOpenInBrowser = "Buka di Browser"
    override val detailTvBadge = "SERIAL TV"
    override val detailMovieBadge = "FILM"
    override val detailSpecials = "Spesial"
    override val detailRuntimeMin: (Int) -> String = { min -> "$min mnt" }
    override val detailSeasonCount: (Int) -> String = { count -> "$count Season" }
    override val detailCreators = "Kreator"
    override val detailDirectors = "Sutradara"
    override val detailWriters = "Penulis"
    override val libraryTitle = "Pustaka"
    override val libraryTabWatchlist = "Watchlist"
    override val libraryTabContinue = "Lanjutkan"
    override val libraryTabHistory = "Riwayat"
    override val librarySortManual = "Manual"
    override val librarySortDate = "Terbaru"
    override val librarySortTitle = "Judul"
    override val librarySortRating = "Rating"
    override val libraryClearAllHistoryTitle = "Hapus Semua Riwayat"
    override val libraryClearAllHistoryBody = "Semua riwayat tonton Anda akan dihapus dari perangkat."
    override val libraryEmptyWatchlistTitle = "Watchlist masih kosong"
    override val libraryEmptyWatchlistSubtitle = "Ketuk ikon bookmark di halaman Detail untuk menyimpan film atau serial."
    override val libraryRestrictedSuffix = " · Terbatas Usia"
    override val libraryRemoveBookmark = "Hapus bookmark"
    override val libraryEmptyContinueTitle = "Belum ada tontonan berlanjut"
    override val libraryEmptyContinueSubtitle = "Progres video yang belum selesai akan muncul di sini untuk dilanjutkan."
    override val libraryClearHistoryCta = "Bersihkan Riwayat"
    override val libraryEmptyHistoryTitle = "Riwayat tonton kosong"
    override val libraryEmptyHistorySubtitle = "Film dan serial yang pernah diputar akan tercatat di sini."
    override val libraryHistoryLast: (Int, Int) -> String = { s, e -> "Terakhir: S$s · E$e" }
    override val libraryRemoveHistory = "Hapus riwayat"
    override val downloadsTitle = "Unduhan Offline"
    override val downloadsStorageUsed: (String) -> String = { size -> "Ruang terpakai: $size" }
    override val downloadsSearchHint = "Cari judul unduhan atau file lokal..."
    override val downloadsSortDate = "Terbaru"
    override val downloadsSortName = "Nama"
    override val downloadsSortSize = "Ukuran"
    override val downloadsSortType = "Tipe"
    override val downloadsEmptyTitle = "Belum ada unduhan offline"
    override val downloadsEmptyFilteredTitle = "Tidak ada unduhan yang cocok"
    override val downloadsEmptySubtitle = "Buka video di pemutar lalu ketuk ikon Unduh untuk menonton saat offline."
    override val downloadsLocalSection = "Video Lokal Perangkat (SAF)"
    override val downloadsScanFolder = "Pindai Folder"
    override val downloadsPlayLocal = "Putar video lokal"
    override val downloadsDeleteTitle = "Hapus Unduhan"
    override val downloadsDeleteBody = "Hapus video ini beserta cache segmen dan subtitle sidecar-nya?"
    override val downloadsDeleteAllTitle = "Hapus Semua Unduhan"
    override val downloadsDeleteAllBody = "Semua file video offline dan subtitle sidecar akan dihapus permanen dari perangkat."
    override val downloadsPlayOffline = "Putar Offline"
    override val downloadsSubCount: (Int) -> String = { n -> "Sub ($n)" }
    override val downloadsPausePct: (Int) -> String = { pct -> "Jeda ($pct%)" }
    override val downloadsEpisodeMeta: (Int, Int) -> String = { s, e -> "S$s · E$e · " }
    override val downloadsDeleteDesc = "Hapus unduhan"
    override val downloadsStatusQueued = "Menunggu"
    override val downloadsStatusDownloading = "Mengunduh"
    override val downloadsStatusPaused = "Dijeda"
    override val downloadsStatusCompleted = "Selesai"
    override val downloadsStatusFailed = "Gagal"
    override val downloadsMsgDeleted = "Unduhan dihapus."
    override val downloadsMsgAllDeleted = "Semua unduhan telah dihapus."
    override val downloadsMsgLocalFound: (Int) -> String = { count -> "Ditemukan $count video lokal." }
    override val downloadsMsgSubNotAvailable = "Layanan subtitle tidak tersedia."
    override val downloadsMsgSubAdded = "Subtitle ditambahkan ke unduhan."
    override val downloadsMsgSubSaveFailed = "Gagal menyimpan sidecar subtitle."
    override val downloadsMsgSubDownloadFailed = "Gagal mengunduh subtitle."
    override val downloadErrInvalidUrl = "URL stream tidak valid untuk diunduh."
    override val downloadErrNotFound = "Data unduhan tidak ditemukan."
    override val downloadErrSubSourceMissing = "File subtitle sumber tidak ditemukan."
    override val downloadFailedCode: (Int) -> String = { code -> "Gagal mengunduh (kode $code)" }
    override val downloadNotifEpisode: (String, Int, Int) -> String = { title, s, e -> "$title · S${s}E$e" }
    override val downloadChannelName = "Unduhan Video"
    override val downloadChannelDesc = "Progres unduhan video offline Streambert"
    override val alertsChannelName = "Status Selesai & Episode Baru"
    override val alertsChannelDesc = "Notifikasi saat unduhan selesai atau episode baru rilis"
    override val downloadCompleteTitle = "Unduhan Selesai"
    override val newEpisodeBody: (String) -> String = { ep -> "Episode baru: $ep" }
    override val settingsTitle = "Setelan"
    override val settingsDismiss = "Tutup"
    override val settingsApiSectionTitle = "API Keys & Metadata TMDB"
    override val settingsTmdbTokenLabel = "TMDB API Read Access Token"
    override val settingsVerifySaveTmdb = "Verifikasi & Simpan Token TMDB"
    override val settingsSubdlKeyLabel = "SubDL API Key (Opsional)"
    override val settingsWyzieKeyLabel = "Wyzie API Key (Opsional)"
    override val settingsSaveSubKeys = "Simpan API Key Subtitle"
    override val settingsTmdbLangTitle = "Bahasa Metadata TMDB (mengubah ini membersihkan cache metadata)"
    override val settingsThemeLayoutTitle = "Tema, Tampilan & Tata Letak Home"
    override val settingsThemePresets = "Preset Tema"
    override val settingsAccentColors = "Warna Aksen"
    override val settingsUiLanguage = "Bahasa Antarmuka"
    override val settingsFontScale: (String) -> String = { scale -> "Skala Font: $scale" }
    override val settingsCompactTitle = "Mode Ringkas (Compact Mode)"
    override val settingsCompactSub = "Perkecil jarak antar kartu & daftar agar lebih banyak konten muat"
    override val settingsReduceAnimTitle = "Kurangi Animasi"
    override val settingsReduceAnimSub = "Minimalisir transisi visual di seluruh layar"
    override val settingsHomeRowsTitle = "Urutan & Visibilitas Baris Home"
    override val settingsPlaybackParentalTitle = "Pemutaran, Trailer & Parental Control"
    override val settingsDefaultSource = "Sumber Stream Default (non-anime)"
    override val settingsDefaultAnimeAudio = "Audio Anime Default"
    override val settingsSubOption = "Sub (Jepang + Teks)"
    override val settingsDubOption = "Dub (English)"
    override val settingsPrefSubLang = "Bahasa Subtitle Pilihan"
    override val settingsAniSkipMode = "Mode Skip Intro / Outro (AniSkip)"
    override val settingsAniSkipOff = "Mati"
    override val settingsAniSkipManual = "Tombol Manual"
    override val settingsAniSkipAuto = "Lewati Otomatis"
    override val settingsWatchedThreshold: (Int) -> String = { sec -> "Ambang Ditandai Selesai Sebelum Habis: $sec detik" }
    override val settingsAutoplayNextTitle = "Autoplay Episode Berikutnya"
    override val settingsAutoplayNextSub = "Tampilkan hitung mundur episode selanjutnya menjelang akhir episode TV"
    override val settingsAutoplayCountdown: (Int) -> String = { sec -> "Durasi Hitung Mundur Autoplay: $sec detik" }
    override val settingsInvidiousUrlLabel = "Instance Invidious untuk Trailer"
    override val settingsApplyInvidiousUrl = "Terapkan URL Invidious"
    override val settingsAgeLimitTitle = "Filter Batas Usia (Parental Control)"
    override val settingsRatingCountryTitle = "Standar Negara Rating Usia"
    override val settingsNotifBackupTitle = "Notifikasi & Jadwal Backup"
    override val settingsNotifyDownloadTitle = "Notifikasi Unduhan Selesai"
    override val settingsNotifyDownloadSub = "Tampilkan pengingat saat unduhan video offline selesai"
    override val settingsNotifyEpisodeTitle = "Cek Episode Baru Watchlist"
    override val settingsNotifyEpisodeSub = "Periksa serial TV Watchlist secara berkala setiap 12 jam"
    override val settingsSchedBackupTitle = "Backup Terjadwal Otomatis"
    override val settingsSchedBackupSub = "Tulis berkas JSON ke folder pilihan dan rotasi backup lama"
    override val settingsBackupFreqTitle = "Frekuensi Backup"
    override val settingsBackupKeepCount: (Int) -> String = { count -> "Simpan $count backup terbaru" }
    override val settingsChooseBackupFolder = "Pilih Folder Backup Terjadwal (SAF)"
    override val settingsFolderChosen: (String) -> String = { name -> "Folder: $name" }
    override val settingsFolderChosenGeneric = "Folder terpilih"
    override val settingsBackupSectionTitle = "Backup & Pulihkan Data (JSON)"
    override val settingsBackupSectionDesc = "Ekspor watchlist, riwayat, progres tonton, pencarian, dan preferensi dalam format JSON yang kompatibel dengan Streambert Desktop (35 kunci BACKUP_KEYS)."
    override val settingsExportJson = "Ekspor JSON"
    override val settingsImportJson = "Impor JSON"
    override val settingsAdblockStorageTitle = "Adblock, Penyimpanan & Reset"
    override val settingsTotalDownloadStorage: (String) -> String = { size -> "Total penyimpanan unduhan offline: $size" }
    override val settingsBlockedCount: (Int, Int) -> String = { sess, total -> "Tracker/Iklan diblokir: $sess sesi ini | $total total" }
    override val settingsAdblockStatsBtn = "Statistik Adblock"
    override val settingsClearCacheBtn = "Bersihkan Cache"
    override val settingsResetAllBtn = "Reset Semua Data & API Key"
    override val settingsAboutTitle = "Tentang Aplikasi & Lisensi"
    override val settingsVersion: (String) -> String = { ver -> "Streambert Android v$ver" }
    override val settingsAboutDesc = "Berbasis Streambert Desktop (GPL-3.0). Didukung oleh TMDB API, AniList, AniSkip, SubDL, Wyzie, Invidious, dan AndroidX Media3."
    override val settingsTmdbDisclaimer = "Produk ini menggunakan TMDB API tetapi tidak didukung atau disertifikasi oleh TMDB."
    override val settingsViewLicenseBtn = "Lihat Informasi Lisensi GPL-3.0"
    override val settingsResetDialogTitle = "Reset Aplikasi?"
    override val settingsResetDialogBody = "Semua API key, Watchlist, riwayat tontonan, unduhan offline, dan preferensi akan dihapus permanen."
    override val settingsResetConfirmBtn = "Reset Sekarang"
    override val settingsLicenseDialogTitle = "Lisensi GPL-3.0 & Atribusi"
    override val settingsLicenseDialogBody = "Streambert Android dirilis di bawah GNU General Public License v3.0 (GPL-3.0) mengikuti proyek sumber terbuka Streambert (github.com/truelockmc/streambert).\n\nMetadata film dan serial TV disediakan oleh The Movie Database (TMDB). Subtitle komunitas diambil melalui SubDL dan Wyzie. Segmen intro anime melalui AniSkip."
    override val settingsRowContinue = "Lanjutkan Menonton"
    override val settingsRowRecommended = "Rekomendasi Untuk Anda"
    override val settingsRowTrendingMovies = "Film Populer & Trending"
    override val settingsRowTrendingTv = "Serial TV Trending"
    override val settingsRowTopRated = "Rating Tertinggi"
    override val settingsAgeNoLimit = "Tanpa Batas"
    override val settingsFreqDaily = "Harian"
    override val settingsFreqWeekly = "Mingguan"
    override val settingsFreqMonthly = "Bulanan"
    override val settingsNotifPermHint = "Preferensi disimpan. Aktifkan izin notifikasi di setelan sistem agar pengingat muncul."
    override val settingsWriteFileErr = "Tidak dapat menulis ke berkas tujuan."
    override val settingsExportOk = "Backup JSON berhasil diekspor."
    override val settingsExportErr = "Gagal mengekspor backup JSON."
    override val settingsReadFileErr = "Tidak dapat membaca berkas backup."
    override val settingsOpenFileErr = "Gagal membuka berkas backup."
    override val settingsBackupFolderSelected = "Folder backup terjadwal dipilih."
    override val settingsTmdbRemoved = "TMDB token dihapus."
    override val settingsTmdbVerified = "Token TMDB terverifikasi dan disimpan."
    override val settingsTmdbInvalid = "Token TMDB tidak valid (401/403)."
    override val settingsTmdbUnreachable = "Server TMDB tidak dapat dijangkau."
    override val settingsTmdbHttpErr: (Int) -> String = { code -> "TMDB error HTTP $code." }
    override val settingsSubKeysSaved = "API key subtitle tersimpan."
    override val settingsUiLangUpdated: (String) -> String = { lang -> "Bahasa aplikasi diperbarui ke $lang." }
    override val settingsTmdbLangUpdated: (String) -> String = { tag -> "Bahasa metadata TMDB diubah ke $tag & cache metadata dibersihkan." }
    override val settingsInvidiousSaved = "Instance Invidious disimpan."
    override val settingsImportOk: (Int) -> String = { count -> "Impor backup selesai ($count bagian data diterapkan)." }
    override val settingsImportErr = "Gagal mengimpor file backup."
    override val settingsCacheCleared = "Cache metadata, gambar, subtitle sementara, dan WebView telah dibersihkan."
    override val settingsAppReset = "Aplikasi berhasil direset."
    override val blockedStatsTitle = "Statistik Adblock"
    override val blockedStatsResetSession = "Reset Sesi"
    override val blockedStatsSessionLabel = "Sesi Ini"
    override val blockedStatsAllTimeLabel = "Sepanjang Waktu"
    override val blockedStatsTopDomains = "Domain Teratas yang Diblokir"
    override val blockedStatsEmptySession = "Belum ada request iklan/pelacak yang terblokir pada sesi ini."
    override val playerErrorCode: (String) -> String = { code -> "Gagal memutar video ($code)" }
    override val playerExternalInvalidUrl = "URL stream tidak valid."
    override val playerOpenExternalTitle = "Buka di Pemutar Eksternal"
    override val playerNoStreamForExternal = "Stream belum tersedia untuk pemutar eksternal."
    override val playerNoExternalApp = "Tidak ada pemutar video eksternal terpasang (MPV, VLC, atau MX Player)."
    override val playerSwitchingBackup: (String) -> String = { label -> "Beralih ke sumber cadangan ($label)..." }
    override val playerSearchingHiAnime = "Mencari judul di HiAnime..."
    override val playerLoadingEpisodes = "Memuat daftar episode..."
    override val playerFetchingStream = "Mengambil stream..."
    override val playerHiAnimeFallback: (String) -> String = { label -> "HiAnime tidak tersedia, beralih ke $label..." }
    override val playerHiAnimeFailed = "Gagal memuat stream HiAnime."
    override val playerMovieOnly: (String) -> String = { label -> "$label hanya mendukung pemutaran film." }
    override val playerSearchingImdb = "Mencari IMDb ID..."
    override val playerImdbMissing: (String) -> String = { label -> "IMDb ID tidak ditemukan untuk $label." }
    override val playerSearchingKp = "Mencari Kinopoisk ID..."
    override val playerKpMissing: (String) -> String = { label -> "Kinopoisk ID tidak ditemukan untuk $label." }
    override val playerEmbedBuildFailed: (String) -> String = { label -> "Gagal membangun tautan embed untuk $label." }
    override val playerFindingStreamFrom: (String) -> String = { label -> "Mencari stream dari $label..." }
    override val playerSniffTimeoutFallback: (Long) -> String = { secs -> "Stream tidak tertangkap dalam $secs detik, beralih ke Mode Web." }
    override val playerSourceFallback: (String, String) -> String = { from, to -> "$from tidak tersedia, beralih ke $to." }
    override val playerAniSkipToast: (String) -> String = { label -> "AniSkip: $label" }
    override val playerSubServiceUnavailable = "Layanan subtitle tidak tersedia."
    override val playerSubAttached: (String) -> String = { label -> "Subtitle dipasang: $label" }
    override val playerSubDownloadFailed = "Gagal mengunduh subtitle."
    override val playerDownloadStarted: (String) -> String = { title -> "Unduhan dimulai: $title" }
    override val playerDownloadStartedWithSub: (String) -> String = { title -> "Unduhan dimulai (beserta subtitle English): $title" }
    override val playerDownloadStartFailed = "Gagal memulai unduhan."
    override val playerAutoSkippedIntro = "Melewati Intro"
    override val playerAutoSkippedOutro = "Melewati Outro"
    override val playerOfflineNotFound = "Data unduhan offline tidak ditemukan."
    override val playerPreparingSource: (String) -> String = { label -> "Menyiapkan $label..." }
    override val playerBrightnessPct: (Int) -> String = { pct -> "Kecerahan $pct%" }
    override val playerVolumePct: (Int) -> String = { pct -> "Volume $pct%" }
    override val playerUnlockScreen = "Buka kunci layar"
    override val playerAniSkipChip: (String) -> String = { label -> "Skip: $label" }
    override val playerDownloadOffline = "Unduh offline"
    override val playerExternalPlayer = "Buka di Pemutar Eksternal"
    override val playerPip = "Picture in Picture"
    override val playerQuality = "Kualitas"
    override val playerLockScreen = "Kunci layar"
    override val playerSeekBack = "Mundur 10 detik"
    override val playerSeekForward = "Maju 10 detik"
    override val playerSeekBackHud = "-10 dtk"
    override val playerSeekForwardHud = "+10 dtk"
    override val playerSubOn = "Sub Aktif"
    override val playerSubOff = "Sub Mati"
    override val playerSearchSub = "Cari Sub"
    override val playerWebMode = "Mode Web"
    override val playerSourceChip: (String) -> String = { label -> "Sumber: $label" }
    override val playerBrightnessLabel = "Kecerahan"
    override val playerChooseQuality = "Pilih Kualitas"
    override val playerPreparingStream = "Menyiapkan stream..."
    override val playerChooseSourceBtn = "Pilih Sumber"
    override val playerChooseSourceTitle = "Pilih Sumber Player"
    override val skipIntroBtn = "Lewati Intro"
    override val skipOutroBtn = "Lewati Outro"
    override val autoplayTitle = "Episode Berikutnya Siap"
    override val autoplayCountdown: (Int) -> String = { secs -> "Memutar episode berikutnya dalam $secs detik" }
    override val autoplayEpSub: (Int, Int, String) -> String = { s, e, title -> "S$s · E$e · $title" }
    override val autoplayPlayNow = "Putar Sekarang"
    override val webFallbackBanner: (String, String) -> String = { sourceLabel, tail -> "Mode Web · $sourceLabel$tail" }
    override val webFallbackReload = "Muat ulang"
    override val webFallbackNativeMode = "Mode Native"
    override val webFallbackSourceBtn = "Sumber"
    override val webFallbackHideControls = "Sembunyikan kontrol"
    override val webFallbackShowControls = "Tampilkan kontrol"
    override val webFallbackControlsReady = "Kontrol · Stream Siap"
    override val snifferInitFailed = "Gagal menyiapkan WebView sniffer."
    override val snifferCloudflareFallback = "Cloudflare challenge terdeteksi, beralih ke Mode Web."
    override val snifferPageError = "Gagal memuat halaman embed"
    override val subSheetTitle = "Subtitle"
    override val subAll = "Semua"
    override val subOn = "Aktif"
    override val subOff = "Mati"
    override val subAttachedSection = "Track Terpasang / Terdeteksi"
    override val subActiveBadge = "Aktif"
    override val subSearchOnline = "Cari Subtitle Online"
    override val subReloadSearch = "Muat ulang pencarian subtitle"
    override val subAttachBtn = "Pasang subtitle"
    override val subRepoInvalidTmdbId = "ID media TMDB tidak valid."
    override val subRepoInvalidSubdlPath = "Path unduhan SubDL tidak valid."
    override val subRepoInvalidSubdlUrl = "URL SubDL tidak valid."
    override val subRepoNotFoundInZip = "File subtitle tidak ditemukan dalam arsip ZIP SubDL."
    override val subRepoInvalidWyzieUrl = "URL subtitle Wyzie tidak valid."
    override val subRepoEmptyWyzie = "File subtitle Wyzie kosong."
    override val subRepoInvalidSubdlConfig = "Konfigurasi URL SubDL tidak valid."
    override val subRepoSubdlErr: (Int) -> String = { code -> "SubDL error $code" }
    override val subRepoInvalidSubdlResp = "Respon SubDL tidak valid"
    override val subRepoSubdlNoResults = "SubDL: tidak ada hasil"
    override val subRepoSubdlSearchFailed = "Gagal mencari subtitle di SubDL"
    override val subRepoInvalidWyzieConfig = "Konfigurasi URL Wyzie tidak valid."
    override val subRepoWyzieKeyInvalid: (Int) -> String = { code -> "Wyzie API key tidak valid atau kedaluwarsa ($code)" }
    override val subRepoWyzieErr: (Int) -> String = { code -> "Wyzie error $code" }
    override val subRepoInvalidWyzieResp = "Respon Wyzie tidak valid"
    override val subRepoWyzieNoResults = "Wyzie: tidak ada hasil"
    override val subRepoWyzieSearchFailed = "Gagal mencari subtitle di Wyzie"
    override val subRepoExceedsLimit = "Ukuran unduhan subtitle melebihi batas 10 MB."
    override val zipDecompressLimitExceeded = "Ukuran subtitle terdekompresi melebihi batas aman."
    override val zipArchiveExceedsMb: (Long) -> String = { mb -> "Arsip ZIP melebihi batas dekompresi $mb MB." }
    override val backupInvalidJsonObj = "Format file backup bukan objek JSON yang valid."
    override val backupInvalidDataField = "Field 'data' dalam file backup tidak valid."
    override val backupMediaFallback: (Int) -> String = { id -> "Media #$id" }
}

fun normalizeAppLanguageCode(langCode: String?): String {
    return when (langCode?.trim()?.lowercase()) {
        "id", "in" -> "id"
        else -> "en"
    }
}

fun appStringsFor(langCode: String?): AppStrings {
    return when (normalizeAppLanguageCode(langCode)) {
        "id" -> IndonesianAppStrings
        else -> EnglishAppStrings
    }
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { EnglishAppStrings }

object AppLanguageHolder {
    @Volatile
    var currentLang: String = "en"

    val strings: AppStrings
        get() = appStringsFor(currentLang)
}
