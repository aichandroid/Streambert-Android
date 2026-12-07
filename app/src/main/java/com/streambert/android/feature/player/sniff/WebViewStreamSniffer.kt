package com.streambert.android.feature.player.sniff

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.streambert.android.core.i18n.AppLanguageHolder
import com.streambert.android.feature.player.WebViewCleanupHelper
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.player.fallback.SiteTweaksRegistry
import com.streambert.android.feature.player.model.MediaInterceptKind
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.StreamUrlMatcher
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.model.SubtitleUrlLangExtractor
import com.streambert.android.feature.player.model.WebViewConfigHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference

sealed interface SniffResult {
    data class Success(val stream: ResolvedStream) : SniffResult
    data class ChallengeDetected(val embedUrl: String, val reason: String) : SniffResult
    data class Timeout(val embedUrl: String) : SniffResult
    data class Failed(val embedUrl: String, val reason: String) : SniffResult
}

interface StreamSniffer {
    suspend fun sniff(
        embedUrl: String,
        sourceId: String,
        useCleanUserAgent: Boolean = false,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): SniffResult

    companion object {
        const val DEFAULT_TIMEOUT_MS = 7_000L
    }
}

/**
 * Memuat halaman embed secara tersembunyi (offscreen) untuk menyadap URL `.m3u8`/`.mp4`
 * serta subtitle `.vtt` beserta header `Referer`/`Origin`/`User-Agent`.
 */
class WebViewStreamSniffer(
    private val context: Context,
    private val adBlockRegistry: AdBlockRegistry,
    private val blockStatsTracker: BlockStatsTracker,
) : StreamSniffer {

    override suspend fun sniff(
        embedUrl: String,
        sourceId: String,
        useCleanUserAgent: Boolean,
        timeoutMs: Long,
    ): SniffResult {
        val mainHandler = Handler(Looper.getMainLooper())
        val currentMainUrl = AtomicReference(embedUrl)
        val effectiveUaRef = AtomicReference("")
        val hlsCandidate = AtomicReference<ResolvedStream?>(null)
        val mp4Candidate = AtomicReference<ResolvedStream?>(null)
        val capturedSubtitles = Collections.synchronizedList(mutableListOf<SubtitleTrack>())
        val resultDeferred = CompletableDeferred<SniffResult>()
        val webViewRef = AtomicReference<WebView?>(null)

        var hlsGraceRunnable: Runnable? = null
        var mp4FallbackRunnable: Runnable? = null

        fun snapshotSubtitles(): List<SubtitleTrack> = synchronized(capturedSubtitles) {
            capturedSubtitles.toList()
        }

        fun recordSubtitle(url: String) {
            synchronized(capturedSubtitles) {
                if (capturedSubtitles.none { it.url == url }) {
                    capturedSubtitles.add(
                        SubtitleTrack(
                            url = url,
                            lang = SubtitleUrlLangExtractor.extract(url),
                        ),
                    )
                }
            }
        }

        fun completeWithCandidate(candidate: ResolvedStream) {
            if (!resultDeferred.isCompleted) {
                resultDeferred.complete(
                    SniffResult.Success(
                        candidate.copy(subtitles = snapshotSubtitles()),
                    ),
                )
            }
        }

        try {
            val initError = withContext(Dispatchers.Main.immediate) {
                runCatching {
                    val webView = createConfiguredWebView(
                        useCleanUserAgent = useCleanUserAgent,
                        effectiveUaRef = effectiveUaRef,
                        currentMainUrl = currentMainUrl,
                        onBlockedUrl = { blockedUrl ->
                            blockStatsTracker.recordBlocked(blockedUrl)
                        },
                        onStreamIntercepted = { reqUrl, kind, reqHeaders ->
                            when (kind) {
                                MediaInterceptKind.SUBTITLE -> recordSubtitle(reqUrl)
                                MediaInterceptKind.HLS -> {
                                    val headers = StreamUrlMatcher.buildSafeStreamHeaders(
                                        requestHeaders = reqHeaders,
                                        fallbackPageUrl = currentMainUrl.get(),
                                        fallbackUserAgent = effectiveUaRef.get(),
                                    )
                                    val stream = ResolvedStream(
                                        url = reqUrl,
                                        headers = headers,
                                        sourceId = sourceId,
                                    )
                                    if (hlsCandidate.compareAndSet(null, stream)) {
                                        val r = Runnable {
                                            val cur = hlsCandidate.get()
                                            if (cur != null) completeWithCandidate(cur)
                                        }
                                        hlsGraceRunnable = r
                                        mainHandler.postDelayed(r, HLS_SUBTITLE_GRACE_MS)
                                    }
                                }
                                MediaInterceptKind.MP4 -> {
                                    val headers = StreamUrlMatcher.buildSafeStreamHeaders(
                                        requestHeaders = reqHeaders,
                                        fallbackPageUrl = currentMainUrl.get(),
                                        fallbackUserAgent = effectiveUaRef.get(),
                                    )
                                    val stream = ResolvedStream(
                                        url = reqUrl,
                                        headers = headers,
                                        sourceId = sourceId,
                                    )
                                    if (hlsCandidate.get() == null && mp4Candidate.compareAndSet(null, stream)) {
                                        val r = Runnable {
                                            if (hlsCandidate.get() == null) {
                                                mp4Candidate.get()?.let(::completeWithCandidate)
                                            }
                                        }
                                        mp4FallbackRunnable = r
                                        mainHandler.postDelayed(r, MP4_FALLBACK_DELAY_MS)
                                    }
                                }
                                MediaInterceptKind.NONE -> Unit
                            }
                        },
                        onChallenge = { reason ->
                            if (hlsCandidate.get() == null && mp4Candidate.get() == null) {
                                resultDeferred.complete(SniffResult.ChallengeDetected(embedUrl, reason))
                            }
                        },
                        onMainFrameError = { reason ->
                            if (hlsCandidate.get() == null && mp4Candidate.get() == null) {
                                resultDeferred.complete(SniffResult.Failed(embedUrl, reason))
                            }
                        },
                    )
                    webViewRef.set(webView)
                    webView.loadUrl(embedUrl)
                }.exceptionOrNull()
            }

            if (initError != null) {
                return SniffResult.Failed(
                    embedUrl = embedUrl,
                    reason = initError.message ?: AppLanguageHolder.strings.snifferInitFailed,
                )
            }

            val awaited = withTimeoutOrNull(timeoutMs) {
                resultDeferred.await()
            }
            if (awaited != null) {
                return awaited
            }

            val lateHls = hlsCandidate.get()
            if (lateHls != null) {
                return SniffResult.Success(lateHls.copy(subtitles = snapshotSubtitles()))
            }

            val lateMp4 = mp4Candidate.get()
            if (lateMp4 != null) {
                return SniffResult.Success(lateMp4.copy(subtitles = snapshotSubtitles()))
            }

            return SniffResult.Timeout(embedUrl)
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                hlsGraceRunnable?.let(mainHandler::removeCallbacks)
                mp4FallbackRunnable?.let(mainHandler::removeCallbacks)
                destroyWebViewSafely(webViewRef.getAndSet(null))
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(
        useCleanUserAgent: Boolean,
        effectiveUaRef: AtomicReference<String>,
        currentMainUrl: AtomicReference<String>,
        onBlockedUrl: (String) -> Unit,
        onStreamIntercepted: (String, MediaInterceptKind, Map<String, String>?) -> Unit,
        onChallenge: (String) -> Unit,
        onMainFrameError: (String) -> Unit,
    ): WebView {
        val webView = WebView(context.applicationContext)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            val defaultUa = userAgentString.orEmpty()
            val chosenUa = if (useCleanUserAgent) {
                WebViewConfigHelper.buildCleanMobileUserAgent(defaultUa)
            } else {
                defaultUa
            }
            userAgentString = chosenUa
            effectiveUaRef.set(chosenUa)
        }

        webView.layout(0, 0, OFFSCREEN_WIDTH, OFFSCREEN_HEIGHT)
        webView.setDownloadListener { _, _, _, _, _ -> }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean = false

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                result?.cancel()
                return true
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?,
            ): Boolean {
                result?.cancel()
                return true
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString() ?: return true
                if (!targetUrl.startsWith("http://", ignoreCase = true) &&
                    !targetUrl.startsWith("https://", ignoreCase = true)
                ) {
                    return true
                }
                if (adBlockRegistry.isBlocked(targetUrl)) {
                    onBlockedUrl(targetUrl)
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (!url.isNullOrBlank()) {
                    currentMainUrl.set(url)
                    if (SiteTweaksRegistry.shouldStubPopup(url)) {
                        view?.evaluateJavascript(SiteTweaksRegistry.buildVidriftPopupStubJs(), null)
                    }
                }
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                if (adBlockRegistry.isBlocked(reqUrl)) {
                    onBlockedUrl(reqUrl)
                    return emptyBlockedResponse()
                }
                val kind = StreamUrlMatcher.classify(reqUrl)
                if (kind != MediaInterceptKind.NONE) {
                    onStreamIntercepted(reqUrl, kind, request.requestHeaders)
                }
                return null
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank()) {
                    currentMainUrl.set(url)
                }
                view?.evaluateJavascript(CHALLENGE_INSPECT_JS) { rawJson ->
                    if (rawJson.isNullOrBlank() || rawJson == "null") return@evaluateJavascript
                    runCatching {
                        val obj = JSONObject(rawJson)
                        val title = obj.optString("t", "")
                        val body = obj.optString("b", "")
                        if (StreamUrlMatcher.isCloudflareChallengeHtml(title, body)) {
                            onChallenge(AppLanguageHolder.strings.snifferCloudflareFallback)
                        }
                    }
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    onMainFrameError(error?.description?.toString() ?: AppLanguageHolder.strings.snifferPageError)
                }
            }
        }

        return webView
    }

    private fun emptyBlockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun destroyWebViewSafely(webView: WebView?) {
        WebViewCleanupHelper.cleanupWebView(webView)
    }

    private companion object {
        const val HLS_SUBTITLE_GRACE_MS = 300L
        const val MP4_FALLBACK_DELAY_MS = 1_200L
        const val OFFSCREEN_WIDTH = 1280
        const val OFFSCREEN_HEIGHT = 720
        val CHALLENGE_INSPECT_JS = """
            (function(){
              try {
                return {
                  t: document.title || "",
                  b: (document.body && document.body.innerText ? document.body.innerText : "").slice(0, 400)
                };
              } catch (e) {
                return null;
              }
            })();
        """.trimIndent()
    }
}
