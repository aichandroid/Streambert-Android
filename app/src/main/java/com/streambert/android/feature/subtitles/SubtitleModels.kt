package com.streambert.android.feature.subtitles

data class SubtitleLanguageOption(
    val code: String,
    val label: String,
)

val SUBTITLE_LANGUAGES: List<SubtitleLanguageOption> = listOf(
    SubtitleLanguageOption("en", "English"),
    SubtitleLanguageOption("de", "German"),
    SubtitleLanguageOption("fr", "French"),
    SubtitleLanguageOption("es", "Spanish"),
    SubtitleLanguageOption("it", "Italian"),
    SubtitleLanguageOption("pt", "Portuguese"),
    SubtitleLanguageOption("nl", "Dutch"),
    SubtitleLanguageOption("pl", "Polish"),
    SubtitleLanguageOption("ru", "Russian"),
    SubtitleLanguageOption("ja", "Japanese"),
    SubtitleLanguageOption("ko", "Korean"),
    SubtitleLanguageOption("zh-CN", "Chinese"),
    SubtitleLanguageOption("ar", "Arabic"),
    SubtitleLanguageOption("tr", "Turkish"),
    SubtitleLanguageOption("sv", "Swedish"),
    SubtitleLanguageOption("da", "Danish"),
    SubtitleLanguageOption("cs", "Czech"),
    SubtitleLanguageOption("hu", "Hungarian"),
)

enum class SubtitleProvider(val label: String) {
    SUBDL("SubDL"),
    WYZIE("Wyzie"),
}

data class SubtitleSearchItem(
    val id: String,
    val provider: SubtitleProvider,
    val fileName: String,
    val releaseName: String,
    val language: String,
    val uploader: String,
    val downloadCount: Int = 0,
    val isHearingImpaired: Boolean = false,
    val isAiTranslated: Boolean = false,
    val originalSource: String = "",
    val subdlDownloadPath: String? = null,
    val directUrl: String? = null,
)

sealed interface SubtitleSearchResult {
    data class Success(
        val items: List<SubtitleSearchItem>,
        val provider: SubtitleProvider,
    ) : SubtitleSearchResult

    data class Error(
        val message: String,
        val isWyzieAuthError: Boolean = false,
    ) : SubtitleSearchResult
}

data class DownloadedSubtitleFile(
    val id: String,
    val fileName: String,
    val fileUriString: String,
    val language: String,
    val label: String,
    val provider: SubtitleProvider,
)
