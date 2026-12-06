package seyir.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import seyir.app.AppController
import seyir.app.Screen
import seyir.app.i18n.LocalStrings

@Composable
fun GuideScreen(controller: AppController) {
    val t = LocalStrings.current
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 48.dp)) {
            Box(Modifier.widthIn(max = 920.dp + PageGutter * 2)) {
                ScreenHeader(t.guideTitle, t.guideSubtitle)
            }
            Column(
                Modifier.padding(horizontal = PageGutter).widthIn(max = 920.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                GuideCard(
                    icon = Icons.Rounded.Extension,
                    title = t.guideReposTitle,
                    body = t.guideReposBody,
                    actionLabel = t.navPlugins,
                    onAction = {
                        controller.pluginsTab = 1
                        controller.navigator.root(Screen.Plugins)
                    },
                )
                GuideCard(
                    icon = Icons.Rounded.PlayCircle,
                    title = t.guidePlaybackTitle,
                    body = t.guidePlaybackBody,
                    actionLabel = t.navSettings,
                    onAction = { controller.navigator.root(Screen.Settings) },
                )
                GuideCard(
                    icon = Icons.Rounded.Group,
                    title = t.guidePartyTitle,
                    body = t.guidePartyBody,
                    actionLabel = t.navWatchParty,
                    onAction = { controller.openWatchParty() },
                )
                GuideCard(
                    icon = Icons.Rounded.Keyboard,
                    title = t.guideShortcutsTitle,
                    body = t.guideShortcutsBody,
                )
                GuideCard(
                    icon = Icons.Rounded.Tune,
                    title = t.guideAdvancedTitle,
                    body = t.guideAdvancedBody,
                    actionLabel = t.navSettings,
                    onAction = { controller.navigator.root(Screen.Settings) },
                )
            }
        }
        ScrollBar(scroll)
    }
}

@Composable
private fun GuideCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(SeyirColors.surface)
            .border(1.dp, SeyirColors.hairline, shape)
            .padding(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = SeyirColors.accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (actionLabel != null && onAction != null) {
                SeyirButton(actionLabel, onAction, kind = ButtonKind.Secondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textSecondary)
    }
}
