package seyir.app

import seyir.app.data.Bookmark
import seyir.app.data.LibraryStore
import seyir.app.data.SeriesPlaybackPrefs
import seyir.app.data.WatchEntry
import seyir.core.player.MpvArgs
import seyir.core.player.MpvLoad
import seyir.core.player.PlayRequest
import seyir.core.player.SubtitlePlanner
import seyir.core.player.SubtitleTrack
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackPreferencesBackupTest {
    @Test
    fun freshLaunchUsesGlobalPresetsAndContinueWatchingUsesSavedPrefs() {
        val saved = SeriesPlaybackPrefs(
            provider = "Anime",
            loadUrl = "https://example.com/a",
            subtitleEnabled = false,
            subtitleLang = "en",
            audioLang = "ja",
            subtitleDelay = 1.5,
        )

        val fresh = resolveEffectivePrefs(
            globalSubLang = "tr",
            globalAudioLang = "en",
            saved = saved,
            session = null,
            fromContinueWatching = false,
        )
        assertTrue(fresh.subtitleEnabled)
        assertEquals("tr", fresh.subtitleLang)
        assertEquals("en", fresh.audioLang)
        assertEquals(0.0, fresh.subtitleDelay)

        val resumed = resolveEffectivePrefs(
            globalSubLang = "tr",
            globalAudioLang = "en",
            saved = saved,
            session = null,
            fromContinueWatching = true,
        )
        assertFalse(resumed.subtitleEnabled)
        assertEquals("en", resumed.subtitleLang)
        assertEquals("ja", resumed.audioLang)
        assertEquals(1.5, resumed.subtitleDelay)

        val globalOff = resolveEffectivePrefs(
            globalSubLang = "off",
            globalAudioLang = "",
            saved = null,
            session = null,
            fromContinueWatching = false,
        )
        assertFalse(globalOff.subtitleEnabled)
        assertEquals(null, globalOff.audioLang)
    }

    @Test
    fun libraryBackupExportAndNonDestructiveMerge() {
        val dir = createTempDirectory("seyir-backup-test").toFile()
        try {
            val backupFile = File(dir, "backup.json")
            val sourceStore = LibraryStore(File(dir, "source.json"))
            sourceStore.record(WatchEntry("P", "https://show/1", "Show 1", null, "Ep 1", "ep1", position = 320.0, duration = 600.0, updatedAt = 2000L))
            sourceStore.toggleBookmark(Bookmark("P", "https://show/1", "Show 1"))
            sourceStore.savePrefs("P", "https://show/1") { it.copy(subtitleEnabled = false, subtitleLang = "en", audioLang = "ja", subtitleDelay = -0.5) }
            sourceStore.exportBackup(backupFile)

            val targetStore = LibraryStore(File(dir, "target.json"))
            targetStore.record(WatchEntry("P", "https://show/2", "Show 2", null, "Ep 1", "ep2", position = 100.0, duration = 600.0, updatedAt = 3000L))
            val (addedHist, addedBookmarks) = targetStore.importBackup(backupFile)

            assertEquals(1, addedHist)
            assertEquals(1, addedBookmarks)
            assertEquals(2, targetStore.history.size)
            assertTrue(targetStore.isBookmarked("P", "https://show/1"))
            val restoredPrefs = targetStore.prefsFor("P", "https://show/1")!!
            assertFalse(restoredPrefs.subtitleEnabled)
            assertEquals("ja", restoredPrefs.audioLang)
            assertEquals(-0.5, restoredPrefs.subtitleDelay)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mpvArgsAndSubtitlePlannerRespectAudioAndSubtitlesOff() {
        val tracks = listOf(SubtitleTrack("http://s/1.vtt", "EN", "en"), SubtitleTrack("http://s/2.vtt", "TR", "tr"))
        val offPlan = SubtitlePlanner.plan(tracks, "tr", enabled = false)
        assertTrue(offPlan.all { !it.select })

        val req = PlayRequest("http://h/v.m3u8", "t", preferredSubtitleLang = "off", subtitlesEnabled = false, preferredAudioLang = "hi")
        val args = MpvArgs.build(req, "ipc")
        assertTrue("--sid=no" in args)
        assertTrue("--alang=hi,hin" in args)

        val loadOpts = MpvLoad.options(req).toMap()
        assertEquals("no", loadOpts["sid"])
        assertEquals("hi,hin", loadOpts["alang"])
    }
}
