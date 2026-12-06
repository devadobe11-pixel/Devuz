package seyir.app

import seyir.app.data.AppSettings
import seyir.app.i18n.EnglishStrings
import seyir.app.i18n.TurkishStrings
import seyir.core.Playable
import seyir.core.player.MediaTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchPartyServiceTest {
    @Test
    fun trackMatchingNormalizesLanguageCodesAcrossMirrors() {
        val en = MediaTrack(id = 1, type = "sub", title = "English [CC]", lang = "eng", selected = false)
        val hi = MediaTrack(id = 2, type = "audio", title = "Hindi Audio", lang = "hin", selected = false)
        assertEquals(en, findMatchingTrack(listOf(en), "en"))
        assertEquals(en, findMatchingTrack(listOf(en), "English"))
        assertEquals(hi, findMatchingTrack(listOf(hi), "hi"))
        assertNull(findMatchingTrack(listOf(en), "ja"))
        assertTrue(EnglishStrings.guideTitle.isNotBlank() && EnglishStrings.guideShortcutsBody.contains("Z / X"))
        assertTrue(TurkishStrings.guideTitle.isNotBlank() && TurkishStrings.guideShortcutsBody.contains("Z / X"))
        assertTrue(shouldShowWhatsNew("1.0.8", "1.0.7", EnglishStrings.whatsNewBody("1.0.8") != null))
        assertFalse(shouldShowWhatsNew("1.0.8", "1.0.8", true))
        assertFalse(shouldShowWhatsNew("1.0.9", "1.0.8", EnglishStrings.whatsNewBody("1.0.9") != null))
    }
    @Test
    fun codeFormattingAndUrlNormalization() {
        assertEquals("K7M49P", normalizeRoomCode("k7m-49p "))
        assertEquals("K7M-49P", formatRoomCode("k7m49p"))
        assertEquals("https://devuz-watch-party.devuz-watch-party.workers.dev", normalizeServerUrl(" "))
        assertEquals("http://127.0.0.1:8787", normalizeServerUrl(" http://127.0.0.1:8787/ "))
        assertEquals("wss://party.example.workers.dev", toWebSocketUrl("https://party.example.workers.dev"))
        assertEquals("ws://127.0.0.1:8787", toWebSocketUrl("http://127.0.0.1:8787"))
    }

    @Test
    fun pickPlayableMatchesUrlOrSeasonEpisode() {
        val e1 = Playable(title = "Ep 1", data = "u1", season = 1, episode = 1)
        val e2 = Playable(title = "Ep 2", data = "u2", season = 1, episode = 2)
        val mByUrl = WatchPartyMedia("p", "p", null, "show", "Show", null, "u2", "Ep 2", 1, 2)
        assertEquals(e2, pickPlayable(listOf(e1, e2), mByUrl))

        val mByEp = WatchPartyMedia("p", "p", null, "show", "Show", null, "different", "Ep 2", 1, 2)
        assertEquals(e2, pickPlayable(listOf(e1, e2), mByEp))
    }

    @Test
    fun driftSeekRespectsToleranceAndCooldown() {
        assertNull(decideDriftSeek(localPos = 101.0, hostPos = 100.0, hostPaused = false, nowMs = 5000, lastSeekAtMs = 0))
        assertEquals(105.0, decideDriftSeek(localPos = 100.0, hostPos = 105.0, hostPaused = false, nowMs = 5000, lastSeekAtMs = 0))
        assertEquals(101.0, decideDriftSeek(localPos = 100.0, hostPos = 101.0, hostPaused = true, nowMs = 5000, lastSeekAtMs = 0))
        assertNull(decideDriftSeek(localPos = 100.0, hostPos = 120.0, hostPaused = false, nowMs = 4000, lastSeekAtMs = 3000))
    }

    @Test
    fun settingsWatchPartyDefaults() {
        val s = AppSettings()
        assertFalse(s.watchPartyInstructionsDismissed)
        assertEquals("", s.watchPartyNickname)
        assertEquals("https://devuz-watch-party.devuz-watch-party.workers.dev", s.watchPartyServerUrl)
    }
}
