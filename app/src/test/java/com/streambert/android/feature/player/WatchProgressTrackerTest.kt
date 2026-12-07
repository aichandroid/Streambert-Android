package com.streambert.android.feature.player

import com.streambert.android.core.storage.InMemoryWatchDataStore
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.core.storage.WatchDataStore
import com.streambert.android.core.storage.WatchKeyBuilder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class WatchProgressTrackerTest {

    @Test
    fun savesProgressEveryFiveSecondsAndFlushesOnExit() = runTest {
        var clockMs = 1_000L
        val store: WatchDataStore = InMemoryWatchDataStore(clock = { clockMs })
        val tracker = WatchProgressTracker(
            watchDataStore = store,
            saveIntervalMs = 5_000L,
            clock = { clockMs },
        )
        val args = PlayerLaunchArgs(
            mediaType = "movie",
            tmdbId = 550,
            title = "Fight Club",
            posterPath = "/poster.jpg",
        )
        val settings = PlaybackSettings()

        // Tick pertama pada 30 detik menyimpan segera
        val tick1 = tracker.onPositionTick(args, 30_000L, 120_000L, isEnded = false, settings, nextEpisode = null)
        assertTrue(tick1.saved)
        assertFalse(tick1.justMarkedWatched)
        assertEquals(25, store.getProgress("movie_550")?.progressPercent)

        // Tick dalam 3 detik berikutnya (< 5 detik) ditahan
        clockMs = 4_000L
        val tick2 = tracker.onPositionTick(args, 33_000L, 120_000L, isEnded = false, settings, nextEpisode = null)
        assertFalse(tick2.saved)
        assertEquals(30_000L, store.getProgress("movie_550")?.positionMs)

        // Tick setelah 5 detik menyimpan lagi + history diperbarui
        clockMs = 6_000L
        val tick3 = tracker.onPositionTick(args, 45_000L, 120_000L, isEnded = false, settings, nextEpisode = null)
        assertTrue(tick3.saved)
        assertEquals(45_000L, store.getProgress("movie_550")?.positionMs)
        assertEquals(1, store.observeHistory(10).first().size)
        assertEquals(1, store.observeContinueWatching(10).first().size)

        // Posisi diperbarui lewat tick belum tersimpan lalu flush saat keluar
        clockMs = 8_000L
        val tick4 = tracker.onPositionTick(args, 47_000L, 120_000L, isEnded = false, settings, nextEpisode = null)
        assertFalse(tick4.saved)
        tracker.flushOnExit(args, settings)
        assertEquals(47_000L, store.getProgress("movie_550")?.positionMs)
    }

    @Test
    fun marksWatchedOnceWhenRemainingDurationReachesThreshold() = runTest {
        var clockMs = 1_000L
        val store = InMemoryWatchDataStore(clock = { clockMs })
        val tracker = WatchProgressTracker(
            watchDataStore = store,
            saveIntervalMs = 5_000L,
            clock = { clockMs },
        )
        val args = PlayerLaunchArgs(mediaType = "movie", tmdbId = 603, title = "The Matrix")
        val settings = PlaybackSettings(watchedThresholdSeconds = 20)

        // Sisa 18 detik (<= threshold 20 detik) menandai watched dan menghilangkan dari Continue Watching
        val nearEnd = tracker.onPositionTick(
            args = args,
            positionMs = 102_000L,
            durationMs = 120_000L,
            isEnded = false,
            settings = settings,
            nextEpisode = null,
        )
        assertTrue(nearEnd.justMarkedWatched)
        assertTrue(nearEnd.saved)
        assertTrue(store.isWatched(WatchKeyBuilder.progressKey("movie", 603)))
        assertTrue(store.observeContinueWatching(10).first().isEmpty())

        // Tick berikutnya di dalam threshold tidak menandai ulang ganda
        clockMs = 7_000L
        val repeat = tracker.onPositionTick(
            args = args,
            positionMs = 115_000L,
            durationMs = 120_000L,
            isEnded = true,
            settings = settings,
            nextEpisode = null,
        )
        assertFalse(repeat.justMarkedWatched)
    }

    @Test
    fun triggersAutoplayOnlyForEligibleTvEpisodesAndHonorsCountdownModes() = runTest {
        val today = LocalDate.of(2026, 12, 7)
        val store = InMemoryWatchDataStore()
        val tracker = WatchProgressTracker(
            watchDataStore = store,
            todayProvider = { today },
        )
        val tvArgs = PlayerLaunchArgs(
            mediaType = "tv",
            tmdbId = 1399,
            title = "Show",
            seasonNumber = 1,
            episodeNumber = 1,
        )
        val settings = PlaybackSettings(watchedThresholdSeconds = 20, autoplayNextEnabled = true)

        val unreleased = NextEpisodeCandidate(1, 2, "Ep 2", airDate = "2026-12-20")
        assertFalse(isNextEpisodeEligible(unreleased, today))

        val restricted = NextEpisodeCandidate(1, 2, "Ep 2", airDate = "2026-12-01", isAgeRestricted = true)
        assertFalse(isNextEpisodeEligible(restricted, today))

        val valid = NextEpisodeCandidate(1, 2, "Ep 2", airDate = "2026-12-01")
        assertTrue(isNextEpisodeEligible(valid, today))

        val blockedOutcome = tracker.onPositionTick(
            args = tvArgs,
            positionMs = 105_000L,
            durationMs = 120_000L,
            isEnded = false,
            settings = settings,
            nextEpisode = unreleased,
        )
        assertFalse(blockedOutcome.shouldTriggerAutoplay)

        tracker.resetForNewMedia()
        val okOutcome = tracker.onPositionTick(
            args = tvArgs,
            positionMs = 105_000L,
            durationMs = 120_000L,
            isEnded = false,
            settings = settings,
            nextEpisode = valid,
        )
        assertTrue(okOutcome.shouldTriggerAutoplay)

        // Uji AutoplayCountdownController hitung mundur 3 detik, batal, & manual 0 detik
        val launched = mutableListOf<NextEpisodeCandidate>()
        val controller = AutoplayCountdownController(this, onAutoPlayNow = { launched.add(it) })

        controller.start(valid, countdownSeconds = 3)
        advanceTimeBy(1_500L)
        val mid = controller.state.value as? AutoplayState.Countdown
        assertNotNull(mid)
        assertFalse(mid!!.isManualOnly)
        advanceUntilIdle()
        assertEquals(1, launched.size)
        assertEquals(AutoplayState.Hidden, controller.state.value)

        controller.start(valid, countdownSeconds = 5)
        controller.cancel()
        advanceUntilIdle()
        assertEquals(1, launched.size)
        assertEquals(AutoplayState.Hidden, controller.state.value)

        controller.start(valid, countdownSeconds = 0)
        advanceTimeBy(5_000L)
        val manualState = controller.state.value as? AutoplayState.Countdown
        assertNotNull(manualState)
        assertTrue(manualState!!.isManualOnly)
        assertEquals(1, launched.size)
        controller.playNow()
        assertEquals(2, launched.size)
    }
}
