package com.streambert.android.feature.player.fallback

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

data class SiteTweakRule(
    val hosts: List<String>,
    val css: String,
)

/**
 * Aturan CSS per-host dan stub popup untuk player WebView (porting dari siteTweaks.js & index.js).
 */
object SiteTweaksRegistry {
    val POPUP_STUB_HOSTS: Set<String> = setOf("vidrift.net", "vidrift.in")

    val SITE_RULES: List<SiteTweakRule> = listOf(
        SiteTweakRule(
            hosts = listOf("on.kinohub.vip"),
            css = onlyElementCss("section.player_section"),
        ),
        SiteTweakRule(
            hosts = listOf("aether.ist"),
            css = hideCss(
                "div:has(> .top-content)",
                ".top-content",
                """[id="__overlayRouter::episodes"]""",
                """[id="__overlayRouter::episodes"] + button""",
                """a.tabbable[class*="cancelHover"]""",
                """button.tabbable.p-2.rounded-full:has(> span.text-xl > svg[width="18"][height="18"])""",
            ),
        ),
        SiteTweakRule(
            hosts = listOf("vidnest.fun"),
            css = hideCss(".popup-selector", "#overlay-id"),
        ),
        SiteTweakRule(
            hosts = listOf("frembed.uno"),
            css = hideCss(".popup-selector"),
        ),
    )

    fun findRule(url: String?): SiteTweakRule? {
        val host = extractHost(url) ?: return null
        return SITE_RULES.firstOrNull { rule ->
            rule.hosts.any { matchesHost(host, it.lowercase()) }
        }
    }

    fun findCssForUrl(url: String?): String? = findRule(url)?.css

    fun buildCssInjectionJs(css: String): String {
        val escaped = buildString(css.length + 16) {
            for (ch in css) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '<' -> append("\\u003c")
                    else -> append(ch)
                }
            }
        }
        return """
            (function(){
              var id = "streambert-site-tweaks";
              var style = document.getElementById(id);
              if (!style) {
                style = document.createElement("style");
                style.id = id;
                (document.head || document.documentElement).appendChild(style);
              }
              style.textContent = "$escaped";
            })();
        """.trimIndent()
    }

    fun shouldStubPopup(url: String?): Boolean {
        val host = extractHost(url) ?: return false
        return POPUP_STUB_HOSTS.any { matchesHost(host, it) }
    }

    fun buildVidriftPopupStubJs(): String {
        return """
            (function(){
              if (window.__sbPopupStubbed) return;
              window.__sbPopupStubbed = true;
              window.open = function() {
                var stub = {
                  closed: false,
                  focus: function(){},
                  blur: function(){},
                  close: function(){ this.closed = true; },
                  postMessage: function(){},
                  location: { href: "about:blank" }
                };
                return stub;
              };
            })();
        """.trimIndent()
    }

    private fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url.toHttpUrlOrNull()?.host?.lowercase()
            ?: runCatching { URI(url).host?.lowercase() }.getOrNull()
    }

    private fun matchesHost(host: String, pattern: String): Boolean =
        host == pattern || host.endsWith(".$pattern")

    private fun onlyElementCss(selector: String): String = """
        html, body {
          overflow: hidden !important;
          background: #000 !important;
        }
        body * {
          visibility: hidden !important;
        }
        $selector,
        $selector * {
          visibility: visible !important;
        }
        $selector {
          position: fixed !important;
          inset: 0 !important;
          width: 100vw !important;
          height: 100vh !important;
          max-width: none !important;
          margin: 0 !important;
          z-index: 2147483647 !important;
          background: #000 !important;
          overflow: auto !important;
        }
    """.trimIndent()

    private fun hideCss(vararg selectors: String): String =
        "${selectors.joinToString(",\n")} { display: none !important; }"
}
