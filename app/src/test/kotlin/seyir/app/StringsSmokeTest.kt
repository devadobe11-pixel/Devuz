package seyir.app

import seyir.app.i18n.EnglishStrings
import seyir.app.i18n.I18n
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StringsSmokeTest {
    @Test
    fun singleDefaultLanguageIsEnglish() {
        assertEquals(EnglishStrings, I18n.resolve("tr"))
        assertEquals(EnglishStrings, I18n.resolve("system"))
        assertEquals("en", seyir.app.data.AppSettings().subtitleLang)
    }

    @Test
    fun missingDllExitCodeExplainsFix() {
        assertTrue(EnglishStrings.playerExitedWithCode(-1073741515, "").contains("missing Windows DLL"))
        assertTrue(EnglishStrings.playerExitedWithCode(2, "bad stream").contains("exited with code 2: bad stream"))
    }

    @Test
    fun mpvMissingErrorIncludesBrewOnMac() {
        assertTrue(EnglishStrings.mpvMissingError(linux = false, mac = true).contains("brew install mpv"))
        assertTrue(EnglishStrings.mpvMissingError(linux = true, mac = false).contains("sudo apt install mpv"))
    }
}
