package com.streambert.android.feature.player.fallback

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.feature.player.WebViewCleanupHelper
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import com.streambert.android.feature.player.adblock.BlockStatsTracker
import com.streambert.android.feature.player.model.MediaInterceptKind
import com.streambert.android.feature.player.model.ResolvedStream
import com.streambert.android.feature.player.model.StreamUrlMatcher
import com.streambert.android.feature.player.model.SubtitleTrack
import com.streambert.android.feature.player.model.SubtitleUrlLangExtractor
import com.streambert.android.feature.player.model.WebViewConfigHelper
import com.streambert.android.feature.player.source.PlayerSourceRegistry
import com.streambert.android.feature.player.ui.SourcePickerDialog
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

private const val POPUP_STUB_CLEANUP_DELAY_MS = 5_000L

/**
 * Pemutar WebView cadangan interaktif dengan pemblokiran iklan/popup,
 * stub khusus Vidrift, injeksi CSS SiteTweaks, fullscreen HTML5, serta
 * intersepsi pasif `.m3u8`/`.vtt` untuk kembali ke ExoPlayer atau pemutar eksternal.
 */
@Composable
fun WebViewFallbackPlayer(
    embedUrl: String,
    sourceId: String,
    title: String,
    subtitleLine: String?,
    isAnime: Boolean,
    isTv: Boolean,
    dubMode: String,
    useCleanUserAgent: Boolean,
    fallbackNotice: String?,
    hasCapturedStream: Boolean,
    adBlockRegistry: AdBlockRegistry,
    blockStatsTracker: BlockStatsTracker,
    onStreamCaptured: (ResolvedStream) -> Unit,
    onSubtitleCaptured: (SubtitleTrack) -> Unit,
    onSwitchToNativeMode: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onSelectSource: (String) -> Unit,
    onSwitchDubMode: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current

    var barVisible by remember { mutableStateOf(true) }
    var showSourceDialog by remember { mutableStateOf(false) }
    var isCustomFullscreen by remember { mutableStateOf(false) }

    val sourceIdState = rememberUpdatedState(sourceId)
    val onStreamCapturedState = rememberUpdatedState(onStreamCaptured)
    val onSubtitleCapturedState = rememberUpdatedState(onSubtitleCaptured)

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val currentMainUrl = remember { AtomicReference(embedUrl) }
    val effectiveUaRef = remember { AtomicReference("") }
    val defaultUaRef = remember { AtomicReference("") }

    val dummyWebViews = remember { mutableListOf<WebView>() }
    val dummyCleanups = remember { mutableListOf<Runnable>() }
    var activeCustomView by remember { mutableStateOf<View?>(null) }
    var activeCustomCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val webHolder = remember(context) {
        val rootContainer = FrameLayout(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
        }
        val fullscreenContainer = FrameLayout(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
            visibility = View.GONE
        }
        val webView = WebView(context).apply {
            setBackgroundColor(AndroidColor.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }

        configureFallbackWebView(
            webView = webView,
            fullscreenContainer = fullscreenContainer,
            defaultUaRef = defaultUaRef,
            effectiveUaRef = effectiveUaRef,
            currentMainUrl = currentMainUrl,
            adBlockRegistry = adBlockRegistry,
            blockStatsTracker = blockStatsTracker,
            mainHandler = mainHandler,
            dummyWebViews = dummyWebViews,
            dummyCleanups = dummyCleanups,
            getSourceId = { sourceIdState.value },
            onStreamCaptured = { onStreamCapturedState.value(it) },
            onSubtitleCaptured = { onSubtitleCapturedState.value(it) },
            onEnterFullscreen = { customView, callback ->
                activeCustomView = customView
                activeCustomCallback = callback
                isCustomFullscreen = true
            },
            onExitFullscreen = {
                activeCustomView = null
                activeCustomCallback = null
                isCustomFullscreen = false
            },
        )

        rootContainer.addView(webView)
        rootContainer.addView(
            fullscreenContainer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        Triple(rootContainer, webView, fullscreenContainer)
    }

    val (rootContainer, webView, fullscreenContainer) = webHolder

    fun exitHtmlFullscreen() {
        val customView = activeCustomView
        if (customView != null) {
            fullscreenContainer.removeView(customView)
            fullscreenContainer.visibility = View.GONE
            webView.visibility = View.VISIBLE
            activeCustomCallback?.onCustomViewHidden()
            activeCustomView = null
            activeCustomCallback = null
            isCustomFullscreen = false
        }
    }

    BackHandler(enabled = isCustomFullscreen) {
        exitHtmlFullscreen()
    }

    LaunchedEffect(embedUrl, useCleanUserAgent) {
        applyUserAgent(
            webView = webView,
            defaultUa = defaultUaRef.get(),
            useCleanUserAgent = useCleanUserAgent,
            effectiveUaRef = effectiveUaRef,
        )
        currentMainUrl.set(embedUrl)
        webView.loadUrl(embedUrl)
    }

    DisposableEffect(webView) {
        onDispose {
            dummyCleanups.forEach(mainHandler::removeCallbacks)
            dummyCleanups.clear()
            dummyWebViews.toList().forEach(::destroyWebViewSafely)
            dummyWebViews.clear()
            exitHtmlFullscreen()
            destroyWebViewSafely(webView)
            rootContainer.removeAllViews()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { rootContainer },
            modifier = Modifier.fillMaxSize(),
        )

        if (!isCustomFullscreen) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                AnimatedVisibility(visible = barVisible) {
                    Surface(
                        color = Color(0xCC0D0D0D),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                IconButton(onClick = onBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = strings.back,
                                        tint = Color.White,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = strings.webFallbackBanner(
                                        PlayerSourceRegistry.find(sourceId).label,
                                        subtitleLine.orEmpty(),
                                    ).let { raw ->
                                        if (subtitleLine.isNullOrBlank()) raw.removeSuffix(" · ") else raw
                                    }
                                    Text(
                                        text = meta,
                                        color = Color.White.copy(alpha = 0.75f),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                IconButton(onClick = { webView.reload() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = strings.webFallbackReload,
                                        tint = Color.White,
                                    )
                                }

                                if (isAnime) {
                                    TextButton(
                                        onClick = {
                                            val nextMode = if (dubMode == "sub") "dub" else "sub"
                                            onSwitchDubMode(nextMode)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                    ) {
                                        Text(
                                            text = dubMode.uppercase(Locale.US),
                                            color = palette.accent2,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                if (hasCapturedStream) {
                                    IconButton(onClick = onOpenExternalPlayer) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = strings.playerExternalPlayer,
                                            tint = Color.White,
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = onSwitchToNativeMode,
                                    border = BorderStroke(1.dp, palette.accent2),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = palette.accent2,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.webFallbackNativeMode, style = MaterialTheme.typography.labelMedium)
                                }

                                TextButton(
                                    onClick = { showSourceDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                        tint = palette.accent2,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.webFallbackSourceBtn, color = Color.White, style = MaterialTheme.typography.labelMedium)
                                }

                                IconButton(onClick = { barVisible = false }) {
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandLess,
                                        contentDescription = strings.webFallbackHideControls,
                                        tint = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!barVisible) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, end = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Card(
                            onClick = { barVisible = true },
                            colors = CardDefaults.cardColors(containerColor = Color(0xAA0D0D0D)),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = strings.webFallbackShowControls,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = if (hasCapturedStream) strings.webFallbackControlsReady else strings.webFallbackShowControls,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                if (!fallbackNotice.isNullOrBlank() && barVisible) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xBB161616)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = fallbackNotice,
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (showSourceDialog) {
            SourcePickerDialog(
                selectedSourceId = sourceId,
                isAnime = isAnime,
                isTv = isTv,
                onSelect = {
                    showSourceDialog = false
                    onSelectSource(it)
                },
                onDismiss = { showSourceDialog = false },
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureFallbackWebView(
    webView: WebView,
    fullscreenContainer: FrameLayout,
    defaultUaRef: AtomicReference<String>,
    effectiveUaRef: AtomicReference<String>,
    currentMainUrl: AtomicReference<String>,
    adBlockRegistry: AdBlockRegistry,
    blockStatsTracker: BlockStatsTracker,
    mainHandler: Handler,
    dummyWebViews: MutableList<WebView>,
    dummyCleanups: MutableList<Runnable>,
    getSourceId: () -> String,
    onStreamCaptured: (ResolvedStream) -> Unit,
    onSubtitleCaptured: (SubtitleTrack) -> Unit,
    onEnterFullscreen: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onExitFullscreen: () -> Unit,
) {
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = false
        useWideViewPort = true
        loadWithOverviewMode = true
        val initialUa = userAgentString.orEmpty()
        defaultUaRef.set(initialUa)
        effectiveUaRef.set(initialUa)
    }

    webView.setDownloadListener { _, _, _, _, _ -> }

    webView.webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?,
        ): Boolean {
            if (!SiteTweaksRegistry.shouldStubPopup(currentMainUrl.get()) || resultMsg == null) {
                return false
            }
            val hostView = view ?: return false
            val dummy = createPopupStubWebView(hostView)
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: run {
                destroyWebViewSafely(dummy)
                return false
            }
            dummyWebViews.add(dummy)
            transport.webView = dummy
            resultMsg.sendToTarget()

            val cleanup = object : Runnable {
                override fun run() {
                    dummyCleanups.remove(this)
                    dummyWebViews.remove(dummy)
                    destroyWebViewSafely(dummy)
                }
            }
            dummyCleanups.add(cleanup)
            mainHandler.postDelayed(cleanup, POPUP_STUB_CLEANUP_DELAY_MS)
            return true
        }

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

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null || callback == null) return
            fullscreenContainer.removeAllViews()
            fullscreenContainer.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            fullscreenContainer.visibility = View.VISIBLE
            webView.visibility = View.GONE
            onEnterFullscreen(view, callback)
        }

        override fun onHideCustomView() {
            fullscreenContainer.removeAllViews()
            fullscreenContainer.visibility = View.GONE
            webView.visibility = View.VISIBLE
            onExitFullscreen()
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
                blockStatsTracker.recordBlocked(targetUrl)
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

        override fun onPageCommitVisible(view: WebView?, url: String?) {
            injectSiteScripts(view, url)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (!url.isNullOrBlank()) {
                currentMainUrl.set(url)
            }
            injectSiteScripts(view, url)
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            if (!url.isNullOrBlank()) {
                currentMainUrl.set(url)
            }
            injectSiteScripts(view, url)
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val reqUrl = request?.url?.toString() ?: return null
            if (adBlockRegistry.isBlocked(reqUrl)) {
                blockStatsTracker.recordBlocked(reqUrl)
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            when (StreamUrlMatcher.classify(reqUrl)) {
                MediaInterceptKind.HLS, MediaInterceptKind.MP4 -> {
                    val headers = StreamUrlMatcher.buildSafeStreamHeaders(
                        requestHeaders = request.requestHeaders,
                        fallbackPageUrl = currentMainUrl.get(),
                        fallbackUserAgent = effectiveUaRef.get(),
                    )
                    val stream = ResolvedStream(
                        url = reqUrl,
                        headers = headers,
                        sourceId = getSourceId(),
                    )
                    mainHandler.post { onStreamCaptured(stream) }
                }
                MediaInterceptKind.SUBTITLE -> {
                    val track = SubtitleTrack(
                        url = reqUrl,
                        lang = SubtitleUrlLangExtractor.extract(reqUrl),
                    )
                    mainHandler.post { onSubtitleCaptured(track) }
                }
                MediaInterceptKind.NONE -> Unit
            }
            return null
        }
    }
}

private fun injectSiteScripts(view: WebView?, url: String?) {
    if (view == null || url.isNullOrBlank()) return
    if (SiteTweaksRegistry.shouldStubPopup(url)) {
        view.evaluateJavascript(SiteTweaksRegistry.buildVidriftPopupStubJs(), null)
    }
    SiteTweaksRegistry.findCssForUrl(url)?.let { css ->
        view.evaluateJavascript(SiteTweaksRegistry.buildCssInjectionJs(css), null)
    }
}

private fun applyUserAgent(
    webView: WebView,
    defaultUa: String,
    useCleanUserAgent: Boolean,
    effectiveUaRef: AtomicReference<String>,
) {
    val targetUa = if (useCleanUserAgent) {
        WebViewConfigHelper.buildCleanMobileUserAgent(defaultUa)
    } else {
        defaultUa
    }
    if (targetUa.isNotBlank() && webView.settings.userAgentString != targetUa) {
        webView.settings.userAgentString = targetUa
    }
    effectiveUaRef.set(targetUa)
}

private fun createPopupStubWebView(hostView: WebView): WebView {
    return WebView(hostView.context).apply {
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                view?.stopLoading()
                return true
            }
        }
    }
}

private fun destroyWebViewSafely(webView: WebView) {
    WebViewCleanupHelper.cleanupWebView(webView)
}
