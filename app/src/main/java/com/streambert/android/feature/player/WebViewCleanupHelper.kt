package com.streambert.android.feature.player

import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient

interface CleanableWebView {
    fun stopLoading()
    fun detachClients()
    fun loadBlank()
    fun clearHistory()
    fun removeFromParent()
    fun removeAllViews()
    fun clearCache(includeDiskFiles: Boolean)
    fun destroy()
}

/**
 * Menghentikan aktivitas WebView, memutus client & parent ViewGroup, membersihkan riwayat/cache,
 * dan memanggil `destroy()` agar tidak menyisakan kebocoran memori setelah pemutaran.
 */
object WebViewCleanupHelper {

    fun cleanup(
        target: CleanableWebView?,
        clearCache: Boolean = false,
    ) {
        target ?: return
        runCatching { target.stopLoading() }
        runCatching { target.detachClients() }
        runCatching { target.loadBlank() }
        runCatching { target.clearHistory() }
        runCatching { target.removeFromParent() }
        runCatching { target.removeAllViews() }
        if (clearCache) {
            runCatching { target.clearCache(true) }
        }
        runCatching { target.destroy() }
    }

    fun cleanupWebView(
        webView: WebView?,
        clearCache: Boolean = false,
    ) {
        webView ?: return
        cleanup(AndroidCleanableWebView(webView), clearCache = clearCache)
    }

    fun clearSharedWebViewStorage() {
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        runCatching { CookieManager.getInstance().flush() }
        runCatching { WebStorage.getInstance().deleteAllData() }
    }

    private class AndroidCleanableWebView(
        private val webView: WebView,
    ) : CleanableWebView {
        override fun stopLoading() {
            webView.stopLoading()
        }

        override fun detachClients() {
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            webView.setDownloadListener(null)
        }

        override fun loadBlank() {
            webView.loadUrl("about:blank")
        }

        override fun clearHistory() {
            webView.clearHistory()
        }

        override fun removeFromParent() {
            (webView.parent as? ViewGroup)?.removeView(webView)
        }

        override fun removeAllViews() {
            webView.removeAllViews()
        }

        override fun clearCache(includeDiskFiles: Boolean) {
            webView.clearCache(includeDiskFiles)
        }

        override fun destroy() {
            webView.destroy()
        }
    }
}
