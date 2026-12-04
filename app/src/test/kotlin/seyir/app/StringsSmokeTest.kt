package seyir.app

import seyir.app.i18n.EnglishStrings
import seyir.app.i18n.TurkishStrings
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class StringsSmokeTest {
    // Uygulama modülündeki testlerin derlenip çalıştığını doğrular
    @Test
    fun languagesDiffer() {
        assertNotEquals(TurkishStrings.cancel, EnglishStrings.cancel)
    }

    @Test
    fun missingDllExitCodeExplainsFix() {
        assertTrue(EnglishStrings.playerExitedWithCode(-1073741515, "").contains("missing Windows DLL"))
        assertTrue(TurkishStrings.playerExitedWithCode(-1073741515, "").contains("eksik Windows DLL"))
        assertTrue(EnglishStrings.playerExitedWithCode(2, "bad stream").contains("exited with code 2: bad stream"))
    }

    @Test
    fun mpvMissingErrorIncludesBrewOnMac() {
        assertTrue(EnglishStrings.mpvMissingError(linux = false, mac = true).contains("brew install mpv"))
        assertTrue(TurkishStrings.mpvMissingError(linux = false, mac = true).contains("brew install mpv"))
        assertTrue(EnglishStrings.mpvMissingError(linux = true, mac = false).contains("sudo apt install mpv"))
    }
}
