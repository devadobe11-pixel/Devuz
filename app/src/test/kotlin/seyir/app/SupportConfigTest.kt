package seyir.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.lagradost.cloudstream3.MainAPI
import org.jetbrains.skia.EncodedImageFormat
import seyir.app.i18n.EnglishStrings
import seyir.app.i18n.LocalStrings
import seyir.app.i18n.TurkishStrings
import seyir.app.ui.DONATION_ADDRESSES
import seyir.app.ui.PageGutter
import seyir.app.ui.ProviderPicker
import seyir.app.ui.QuietIconButton
import seyir.app.ui.SUPPORT_VERIFY_URL
import seyir.app.ui.ScreenHeader
import seyir.app.ui.SeyirColors
import seyir.app.ui.SeyirTheme
import seyir.app.ui.SupportPill
import seyir.app.ui.SupportSection
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SupportConfigTest {
    @Test
    fun `donation addresses match verified maintainer wallets`() {
        assertEquals(
            listOf(
                "USDT (BEP-20)" to "0x02fe87a21993220c9b6de6a19c6fd29c314739b3",
                "USDT (TRC-20)" to "TECtDAZ94c5yBGW2oAaUMCspRejdvkbHLZ",
                "LTC" to "LUdxvLQvND2j6uNQZxy1dTYriVbh9GNusr",
            ),
            DONATION_ADDRESSES.map { it.network to it.address },
        )
        assertTrue(DONATION_ADDRESSES.all { it.address == it.address.trim() && it.address.isNotBlank() })
    }

    @Test
    fun `repository points to maintainer fork and support strings exist`() {
        assertEquals("devadobe11-pixel/Devuz", UpdateService.REPOSITORY)
        assertEquals("https://github.com/devadobe11-pixel/Devuz#support", SUPPORT_VERIFY_URL)
        assertTrue(EnglishStrings.supportPill.isNotBlank())
        assertTrue(TurkishStrings.supportPill.isNotBlank())
        assertTrue(EnglishStrings.verifyOnGitHub.isNotBlank())
        assertTrue(TurkishStrings.verifyOnGitHub.isNotBlank())
        assertTrue(EnglishStrings.supportHint.contains("optional", ignoreCase = true))
        assertTrue(TurkishStrings.supportHint.contains("isteğe bağlı", ignoreCase = true))
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `support buttons trigger support flow and copy copies wallet`() {
        var supportClicks = 0
        val sampleApi = object : MainAPI() {
            override var name = "SampleProvider"
        }
        val homeScene = ImageComposeScene(width = 1440, height = 900, density = Density(1f)) {
            CompositionLocalProvider(LocalStrings provides EnglishStrings) {
                SeyirTheme {
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        val nav = Navigator()
                        Row(Modifier.fillMaxSize().background(SeyirColors.background)) {
                            NavRail(nav) { supportClicks++ }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 22.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(EnglishStrings.navHome, style = MaterialTheme.typography.titleSmall, color = SeyirColors.text)
                                    Spacer(Modifier.weight(1f))
                                    SupportPill(EnglishStrings.supportPill) { supportClicks++ }
                                    Spacer(Modifier.width(8.dp))
                                    ProviderPicker(listOf(sampleApi), sampleApi) {}
                                    Spacer(Modifier.width(8.dp))
                                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                        QuietIconButton(Icons.Rounded.Refresh, EnglishStrings.refresh, filled = true) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            homeScene.render(0L)
            saveShot(homeScene, "devuz_stage1_home_feed.png", 50_000_000L)
            // Click Devuz brand button in NavRail
            clickAt(homeScene, Offset(44f, 54f))
            assertEquals(1, supportClicks)
            // Find and click Support pill by center coordinates
            val supportRect = findFirstNodeBounds(homeScene, EnglishStrings.supportPill)
            clickAt(homeScene, supportRect.center)
            assertEquals(2, supportClicks)
        } finally {
            homeScene.close()
        }

        var copied: String? = null
        var verified = 0
        val settingsScene = ImageComposeScene(width = 1440, height = 900, density = Density(1f)) {
            CompositionLocalProvider(LocalStrings provides EnglishStrings) {
                SeyirTheme {
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        val nav = Navigator().apply { root(Screen.Settings) }
                        Row(Modifier.fillMaxSize().background(SeyirColors.background)) {
                            NavRail(nav) {}
                            Column(Modifier.weight(1f).fillMaxHeight()) {
                                Box(Modifier.widthIn(max = 920.dp + PageGutter * 2)) {
                                    ScreenHeader(EnglishStrings.navSettings) {}
                                }
                                Column(Modifier.padding(horizontal = PageGutter).widthIn(max = 920.dp)) {
                                    SupportSection(onCopy = { copied = it; true }, onVerify = { verified++ })
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            settingsScene.render(0L)
            val copyRect = findFirstNodeBounds(settingsScene, EnglishStrings.copy)
            clickAt(settingsScene, copyRect.center, 100_000_000L)
            assertEquals(DONATION_ADDRESSES.first().address, copied)
            val verifyRect = findFirstNodeBounds(settingsScene, EnglishStrings.verifyOnGitHub)
            clickAt(settingsScene, verifyRect.center, 200_000_000L)
            assertEquals(1, verified)
            saveShot(settingsScene, "devuz_stage1_settings_support.png", 500_000_000L)
        } finally {
            settingsScene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun clickAt(scene: ImageComposeScene, pos: Offset, frameNanos: Long = 0L) {
        scene.sendPointerEvent(PointerEventType.Press, pos)
        scene.sendPointerEvent(PointerEventType.Release, pos)
        scene.render(frameNanos)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun findFirstNodeBounds(scene: ImageComposeScene, text: String): androidx.compose.ui.geometry.Rect {
        val queue = ArrayDeque<SemanticsNode>(scene.semanticsOwners.map { it.rootSemanticsNode })
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val labels = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
            if (labels == text) return node.boundsInRoot
            queue.addAll(node.children)
        }
        error("Semantics node '$text' not found")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun saveShot(scene: ImageComposeScene, filename: String, frameNanos: Long = 0L) {
        val dir = System.getenv("DEVUZ_UI_SHOTS_DIR")?.takeIf { it.isNotBlank() } ?: return
        val bytes = scene.render(frameNanos).encodeToData(EncodedImageFormat.PNG)?.bytes ?: return
        File(dir, filename).writeBytes(bytes)
    }
}
