package seyir.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import seyir.app.data.WatchEntry
import seyir.app.i18n.EnglishStrings
import seyir.app.i18n.LocalStrings
import seyir.app.ui.HistoryPosterCard
import seyir.app.ui.SeyirTheme
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryUiTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `hover close button and secondary right click remove watch history without opening item`() {
        var removed = 0
        var opened = 0
        val entry = WatchEntry("P", "https://x/show", "Test Show", null, "S1 E1", "d1", position = 60.0, duration = 600.0)
        val scene = ImageComposeScene(width = 400, height = 400, density = Density(1f)) {
            CompositionLocalProvider(LocalStrings provides EnglishStrings) {
                SeyirTheme {
                    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                        Box(Modifier.padding(24.dp)) {
                            HistoryPosterCard(
                                entry = entry,
                                playBusy = false,
                                onPlay = {},
                                onOpen = { opened++ },
                                onRemove = { removed++ },
                            )
                        }
                    }
                }
            }
        }
        try {
            scene.render(0L)
            // Hover over poster card so the top-right remove button appears, then click it
            scene.sendPointerEvent(PointerEventType.Move, Offset(80f, 80f))
            scene.render(300_000_000L)
            val closeRect = findByDescription(scene, EnglishStrings.removeFromHistory)
            scene.sendPointerEvent(PointerEventType.Press, closeRect.center, button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, closeRect.center, button = PointerButton.Primary)
            scene.render(400_000_000L)
            assertEquals(1, removed)
            assertEquals(0, opened)

            // Right-click on card to open context menu, then click "Remove from history"
            scene.sendPointerEvent(PointerEventType.Press, Offset(80f, 120f), button = PointerButton.Secondary)
            scene.sendPointerEvent(PointerEventType.Release, Offset(80f, 120f), button = PointerButton.Secondary)
            scene.render(500_000_000L)
            val menuRect = findByText(scene, EnglishStrings.removeFromHistory)
            scene.sendPointerEvent(PointerEventType.Press, menuRect.center, button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, menuRect.center, button = PointerButton.Primary)
            scene.render(600_000_000L)
            assertEquals(2, removed)
            assertEquals(0, opened)
        } finally {
            scene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun findByDescription(scene: ImageComposeScene, description: String): Rect =
        findNode(scene) { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == description } == true
        }.boundsInRoot

    @OptIn(ExperimentalComposeUiApi::class)
    private fun findByText(scene: ImageComposeScene, text: String): Rect =
        findNode(scene) { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } == text
        }.boundsInRoot

    @OptIn(ExperimentalComposeUiApi::class)
    private fun findNode(scene: ImageComposeScene, predicate: (SemanticsNode) -> Boolean): SemanticsNode {
        val queue = ArrayDeque<SemanticsNode>(scene.semanticsOwners.map { it.rootSemanticsNode })
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (predicate(node)) return node
            queue.addAll(node.children)
        }
        error("Expected semantics node not found")
    }
}
