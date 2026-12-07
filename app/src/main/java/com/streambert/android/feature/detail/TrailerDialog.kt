package com.streambert.android.feature.detail

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.feature.player.WebViewCleanupHelper
import com.streambert.android.feature.player.adblock.AdBlockRegistry
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

object TrailerInvidiousRegistry {
    const val DEFAULT_BASE_URL = "https://inv.nadeko.net"

    val FALLBACK_INSTANCES: List<String> = listOf(
        "https://invidious.privacyredirect.com",
        "https://inv.tux.pizza",
        "https://yt.cdaut.de",
        "https://invidious.lunar.icu",
        "https://invidious.protokolla.fi",
        "https://invidious.nerdvpn.de",
        "https://iv.melmac.space",
        "https://invidious.perennialte.ch",
    )

    private val BOT_KEYWORDS = listOf(
        "verifying",
        "antibot",
        "challenge",
        "ddos",
        "please wait",
        "checking your browser",
        "just a moment",
    )

    fun buildOrderedInstances(preferredBaseUrl: String? = null): List<String> {
        val preferred = preferredBaseUrl
            ?.trim()
            ?.trimEnd('/')
            ?.takeIf { it.toHttpUrlOrNull() != null }
            ?: DEFAULT_BASE_URL

        return buildList {
            add(preferred)
            for (fallback in FALLBACK_INSTANCES) {
                val clean = fallback.trimEnd('/')
                if (!contains(clean)) {
                    add(clean)
                }
            }
        }
    }

    fun buildEmbedUrl(instanceBase: String, trailerKey: String): String {
        val cleanBase = instanceBase.trimEnd('/')
        return "$cleanBase/embed/$trailerKey?autoplay=1&listen=0"
    }

    fun buildWatchUrl(instanceBase: String, trailerKey: String): String {
        val cleanBase = instanceBase.trimEnd('/')
        return "$cleanBase/watch?v=$trailerKey"
    }

    fun isBotChallengePage(title: String?, body: String?): Boolean {
        val combined = "${title.orEmpty()}\n${body.orEmpty()}".lowercase()
        return BOT_KEYWORDS.any { combined.contains(it) }
    }
}

@Composable
fun TrailerDialog(
    trailerKey: String,
    title: String,
    preferredInvidiousBase: String?,
    adBlockRegistry: AdBlockRegistry,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val instances = remember(preferredInvidiousBase) {
        TrailerInvidiousRegistry.buildOrderedInstances(preferredInvidiousBase)
    }

    var instanceIndex by remember(trailerKey, instances) { mutableIntStateOf(0) }
    var isLoading by remember(trailerKey, instances) { mutableStateOf(true) }
    var allFailed by remember(trailerKey, instances) { mutableStateOf(false) }
    var statusText by remember(trailerKey, instances) { mutableStateOf(strings.detailLoadingTrailer) }
    val loadGeneration = remember { AtomicInteger(0) }

    val webView = remember(context) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    fun openExternal(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        }
    }

    fun advanceInstance(expectedGen: Int) {
        if (expectedGen != loadGeneration.get()) return
        val next = instanceIndex + 1
        if (next >= instances.size) {
            isLoading = false
            allFailed = true
            statusText = strings.detailTrailerAllFailed
        } else {
            isLoading = true
            allFailed = false
            val hostLabel = instances[next].removePrefix("https://").removePrefix("http://")
            statusText = strings.detailTrailerTrying(hostLabel)
            instanceIndex = next
        }
    }

    DisposableEffect(webView) {
        configureTrailerWebView(
            webView = webView,
            adBlockRegistry = adBlockRegistry,
            getCurrentInstanceBase = { instances.getOrElse(instanceIndex) { TrailerInvidiousRegistry.DEFAULT_BASE_URL } },
            getCurrentGeneration = { loadGeneration.get() },
            onBotOrError = { gen -> advanceInstance(gen) },
            onLoadedSuccess = { gen ->
                if (gen == loadGeneration.get()) {
                    isLoading = false
                    allFailed = false
                }
            },
            onExternalNavigate = { url -> openExternal(url) },
        )

        onDispose {
            WebViewCleanupHelper.cleanupWebView(webView)
        }
    }

    LaunchedEffect(trailerKey, instanceIndex, allFailed) {
        if (!allFailed && instanceIndex in instances.indices) {
            loadGeneration.incrementAndGet()
            val url = TrailerInvidiousRegistry.buildEmbedUrl(instances[instanceIndex], trailerKey)
            webView.loadUrl(url)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = palette.surface),
            border = BorderStroke(1.dp, palette.border),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.detailTrailerTitle(title),
                        color = palette.text,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val base = instances.getOrElse(instanceIndex) {
                                    TrailerInvidiousRegistry.DEFAULT_BASE_URL
                                }
                                openExternal(TrailerInvidiousRegistry.buildWatchUrl(base, trailerKey))
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = strings.detailOpenInBrowser,
                                tint = palette.text,
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.close,
                                tint = palette.text,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { webView },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (isLoading || allFailed) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black)
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            if (allFailed) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = palette.accent2,
                                    modifier = Modifier.size(32.dp),
                                )
                                Text(
                                    text = statusText,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            allFailed = false
                                            isLoading = true
                                            statusText = strings.detailLoadingTrailer
                                            instanceIndex = 0
                                        },
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.retry)
                                    }
                                    Button(
                                        onClick = {
                                            val base = instances.firstOrNull()
                                                ?: TrailerInvidiousRegistry.DEFAULT_BASE_URL
                                            openExternal(
                                                TrailerInvidiousRegistry.buildWatchUrl(base, trailerKey),
                                            )
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accent,
                                            contentColor = Color.White,
                                        ),
                                    ) {
                                        Text(strings.detailOpenInBrowser)
                                    }
                                }
                            } else {
                                CircularProgressIndicator(color = palette.accent)
                                Text(
                                    text = statusText,
                                    color = Color.White.copy(alpha = 0.75f),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureTrailerWebView(
    webView: WebView,
    adBlockRegistry: AdBlockRegistry,
    getCurrentInstanceBase: () -> String,
    getCurrentGeneration: () -> Int,
    onBotOrError: (Int) -> Unit,
    onLoadedSuccess: (Int) -> Unit,
    onExternalNavigate: (String) -> Unit,
) {
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        setSupportMultipleWindows(false)
    }

    webView.setDownloadListener { _, _, _, _, _ -> }
    webView.webChromeClient = WebChromeClient()

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val url = request?.url?.toString() ?: return true
            if (!url.startsWith("http://", ignoreCase = true) &&
                !url.startsWith("https://", ignoreCase = true)
            ) {
                return true
            }
            val instanceBase = getCurrentInstanceBase().trimEnd('/')
            if (!url.startsWith(instanceBase, ignoreCase = true)) {
                onExternalNavigate(url)
                return true
            }
            return false
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val reqUrl = request?.url?.toString() ?: return null
            if (adBlockRegistry.isBlocked(reqUrl)) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
            return null
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            if (url.isNullOrBlank() || url == "about:blank") return
            val gen = getCurrentGeneration()
            view?.evaluateJavascript(DETECT_BOT_JS) { raw ->
                if (gen != getCurrentGeneration()) return@evaluateJavascript
                val isBot = runCatching {
                    val obj = JSONObject(raw ?: "{}")
                    TrailerInvidiousRegistry.isBotChallengePage(
                        title = obj.optString("t", ""),
                        body = obj.optString("b", ""),
                    )
                }.getOrDefault(false)

                if (isBot) {
                    onBotOrError(gen)
                } else {
                    view.evaluateJavascript(INVIDIOUS_SETUP_JS, null)
                    onLoadedSuccess(gen)
                }
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) {
                onBotOrError(getCurrentGeneration())
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?,
        ) {
            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                onBotOrError(getCurrentGeneration())
            }
        }
    }
}

private val DETECT_BOT_JS = """
    (function(){
      try {
        return {
          t: document.title || "",
          b: (document.body && document.body.innerText ? document.body.innerText : "").slice(0, 500)
        };
      } catch (e) {
        return null;
      }
    })();
""".trimIndent()

private val INVIDIOUS_SETUP_JS = """
    (function(){
      if (window.__trailerSetup) return;
      window.__trailerSetup = true;
      var style = document.createElement('style');
      style.textContent = '.player-container .invidious-link, a[href*="/watch"], .vjs-invidious-button { display: none !important; }';
      (document.head || document.documentElement).appendChild(style);
    })();
""".trimIndent()
