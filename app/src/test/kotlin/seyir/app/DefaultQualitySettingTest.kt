package seyir.app

import seyir.app.data.AppSettings
import seyir.app.data.SettingsStore
import seyir.core.hls.QualityPreference
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DefaultQualitySettingTest {
    @Test
    fun `varsayilan kalite en yuksektir ve en iyi kaynak kendiliginden oynar`() {
        val defaults = AppSettings()
        assertEquals(QualityPreference.HIGHEST, QualityPreference.fromId(defaults.defaultQuality))
        assertTrue(defaults.autoPlayBest)
    }

    @Test
    fun `kalite ve autoplay tercihi kaydedilir ve korunur`() {
        val dir = Files.createTempDirectory("seyir-quality-test").toFile()
        try {
            val file = File(dir, "settings.json")
            // Bu alan olmadan yazılmış eski bir dosya
            file.writeText("""{"language":"tr"}""")
            val loaded = SettingsStore(file, null).current
            assertEquals("highest", loaded.defaultQuality)
            assertTrue(loaded.autoPlayBest)

            // Existing user choice (autoPlayBest=false) must stay intact across loads
            val store = SettingsStore(file, null)
            store.update { it.copy(defaultQuality = QualityPreference.P720.id, autoPlayBest = false) }
            val reloaded = SettingsStore(file, null).current
            assertEquals(QualityPreference.P720, QualityPreference.fromId(reloaded.defaultQuality))
            assertFalse(reloaded.autoPlayBest)
        } finally {
            dir.deleteRecursively()
        }
    }
}
