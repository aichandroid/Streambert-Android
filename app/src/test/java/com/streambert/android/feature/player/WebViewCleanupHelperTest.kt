package com.streambert.android.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewCleanupHelperTest {

    private class RecordingWebView(
        private val throwOnLoadBlank: Boolean = false,
    ) : CleanableWebView {
        val events = mutableListOf<String>()

        override fun stopLoading() {
            events.add("stopLoading")
        }

        override fun detachClients() {
            events.add("detachClients")
        }

        override fun loadBlank() {
            events.add("loadBlank")
            if (throwOnLoadBlank) error("boom")
        }

        override fun clearHistory() {
            events.add("clearHistory")
        }

        override fun removeFromParent() {
            events.add("removeFromParent")
        }

        override fun removeAllViews() {
            events.add("removeAllViews")
        }

        override fun clearCache(includeDiskFiles: Boolean) {
            events.add("clearCache:$includeDiskFiles")
        }

        override fun destroy() {
            events.add("destroy")
        }
    }

    @Test
    fun `cleanup invokes lifecycle teardown sequence in expected order`() {
        val target = RecordingWebView()

        WebViewCleanupHelper.cleanup(target, clearCache = false)

        assertEquals(
            listOf(
                "stopLoading",
                "detachClients",
                "loadBlank",
                "clearHistory",
                "removeFromParent",
                "removeAllViews",
                "destroy",
            ),
            target.events,
        )
        assertFalse(target.events.any { it.startsWith("clearCache") })
    }

    @Test
    fun `cleanup with clearCache true clears disk cache before destroy`() {
        val target = RecordingWebView()

        WebViewCleanupHelper.cleanup(target, clearCache = true)

        assertTrue(target.events.contains("clearCache:true"))
        val clearIdx = target.events.indexOf("clearCache:true")
        val destroyIdx = target.events.indexOf("destroy")
        assertTrue(clearIdx in 0 until destroyIdx)
    }

    @Test
    fun `cleanup handles exceptions in intermediate steps and still calls destroy`() {
        val target = RecordingWebView(throwOnLoadBlank = true)

        WebViewCleanupHelper.cleanup(target, clearCache = true)

        assertTrue(target.events.contains("stopLoading"))
        assertTrue(target.events.contains("destroy"))
    }

    @Test
    fun `cleanup handles null safely`() {
        WebViewCleanupHelper.cleanup(null, clearCache = true)
    }
}
