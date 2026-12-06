package seyir.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import seyir.app.AppController
import seyir.app.i18n.LocalStrings
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
fun WatchPartyScreen(controller: AppController) {
    val t = LocalStrings.current
    val wp = controller.watchParty
    var showGuide by remember { mutableStateOf(!controller.settings.watchPartyInstructionsDismissed) }
    var joinCode by remember { mutableStateOf("") }
    var nickname by remember(controller.settings.watchPartyNickname) { mutableStateOf(controller.settings.watchPartyNickname) }
    var serverUrl by remember(controller.settings.watchPartyServerUrl) { mutableStateOf(controller.settings.watchPartyServerUrl) }
    var chatDraft by remember { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(controller.watchPartyFocusTick) {
        if (!controller.settings.watchPartyInstructionsDismissed) showGuide = true
    }

    Box(Modifier.fillMaxSize()) {
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 32.dp)) {
            Box(Modifier.widthIn(max = 920.dp + PageGutter * 2)) {
                ScreenHeader(t.watchPartyTitle, t.watchPartySubtitle) {
                    SeyirButton(t.watchPartyHelp, { showGuide = true }, kind = ButtonKind.Quiet, icon = Icons.AutoMirrored.Rounded.HelpOutline)
                }
            }

            Column(
                Modifier.padding(horizontal = PageGutter).widthIn(max = 920.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Identity & Server settings row
                CardBox {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(t.watchPartyNickname, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(6.dp))
                            SeyirTextField(
                                value = nickname,
                                onValueChange = {
                                    nickname = it
                                    controller.updateSettings { s -> s.copy(watchPartyNickname = it) }
                                },
                                placeholder = wp.effectiveNickname(),
                            )
                        }
                        Column(Modifier.weight(1.4f)) {
                            Text(t.watchPartyServerUrl, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(6.dp))
                            SeyirTextField(
                                value = serverUrl,
                                onValueChange = {
                                    serverUrl = it
                                    controller.updateSettings { s -> s.copy(watchPartyServerUrl = it) }
                                },
                                placeholder = "https://devuz-watch-party.devuz-watch-party.workers.dev",
                            )
                        }
                    }
                }

                wp.error?.let { err ->
                    Text(err, color = SeyirColors.danger, style = MaterialTheme.typography.bodyMedium)
                }
                wp.statusNote?.let { note ->
                    Text(note, color = SeyirColors.accent, style = MaterialTheme.typography.bodyMedium)
                }
                wp.joinStreamError?.let { streamErr ->
                    CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(streamErr, color = SeyirColors.danger, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            SeyirButton(t.watchPartyRetryJoin, { wp.retryParticipantStream() }, kind = ButtonKind.Secondary, icon = Icons.Rounded.Refresh)
                        }
                    }
                }

                if (!wp.active) {
                    val activeMovie = controller.playback.activeContext
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        // Create Room Card
                        CardBox(Modifier.weight(1f)) {
                            Text(t.watchPartyCreate, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            if (activeMovie != null) {
                                Text(
                                    "${activeMovie.showName} — ${activeMovie.item.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SeyirColors.textSecondary,
                                )
                            } else {
                                Text(t.watchPartyCreateNeedMovie, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textMuted)
                            }
                            Spacer(Modifier.height(16.dp))
                            SeyirButton(
                                text = t.watchPartyCreate,
                                onClick = { wp.createRoom() },
                                kind = ButtonKind.Primary,
                                enabled = activeMovie != null && !wp.busy,
                                busy = wp.busy && wp.role == null,
                                icon = Icons.Rounded.AddCircleOutline,
                            )
                        }

                        // Join Room Card
                        CardBox(Modifier.weight(1f)) {
                            Text(t.watchPartyJoin, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            SeyirTextField(
                                value = joinCode,
                                onValueChange = {
                                    joinCode = it.uppercase().take(7)
                                    copied = false
                                },
                                placeholder = t.watchPartyCodeHint,
                                onSubmit = { wp.joinRoom(joinCode) },
                            )
                            Spacer(Modifier.height(14.dp))
                            SeyirButton(
                                text = t.watchPartyJoin,
                                onClick = { wp.joinRoom(joinCode) },
                                kind = ButtonKind.Primary,
                                enabled = !wp.busy,
                                busy = wp.busy,
                                icon = Icons.AutoMirrored.Rounded.Login,
                            )
                        }
                    }
                } else {
                    // Active Room Card
                    CardBox {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(wp.code.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = SeyirColors.accent)
                                wp.media?.let { m ->
                                    Spacer(Modifier.height(4.dp))
                                    Text("${m.showName} · ${m.provider}", style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textSecondary)
                                }
                            }
                            SeyirButton(
                                text = if (copied) t.watchPartyCopied else t.watchPartyCopyCode,
                                onClick = {
                                    val c = wp.code.orEmpty()
                                    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(c), null)
                                    copied = true
                                },
                                kind = ButtonKind.Secondary,
                                icon = Icons.Rounded.ContentCopy,
                            )
                            if (controller.playback.activeContext != null && !controller.playback.embedded.open) {
                                Spacer(Modifier.width(10.dp))
                                SeyirButton(
                                    text = t.watchPartyOpenPlayer,
                                    onClick = { controller.playback.embedded.open = true },
                                    kind = ButtonKind.Primary,
                                    icon = Icons.Rounded.PlayArrow,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            SeyirButton(
                                text = if (wp.isHost) t.watchPartyEnd else t.watchPartyLeave,
                                onClick = { if (wp.isHost) wp.endParty() else wp.leaveParty() },
                                kind = ButtonKind.Secondary,
                            )
                        }

                        if (wp.members.size < 2) {
                            Spacer(Modifier.height(12.dp))
                            Text(t.watchPartyWaitingFriend, style = MaterialTheme.typography.bodySmall, color = SeyirColors.accent)
                        }

                        Spacer(Modifier.height(16.dp))
                        Text(t.watchPartyMembersTitle(wp.members.size, 4), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            wp.members.forEach { member ->
                                val label = if (member.role == "host") "${member.name} (${t.watchPartyHostBadge})" else member.name
                                Chip(label, highlighted = member.role == "host")
                            }
                        }
                    }

                    // Inline Chat preview & quick message box
                    CardBox {
                        Text(t.watchPartyChat, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(wp.messages, key = { it.id }) { msg ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${msg.senderName}: ",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (msg.role == "host") SeyirColors.accent else SeyirColors.text,
                                    )
                                    Text(msg.text, style = MaterialTheme.typography.bodySmall, color = SeyirColors.textSecondary)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SeyirTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it },
                                modifier = Modifier.weight(1f),
                                placeholder = t.watchPartyChatPlaceholder,
                                onSubmit = {
                                    wp.sendChat(chatDraft)
                                    chatDraft = ""
                                },
                            )
                            SeyirButton(t.watchPartySend, {
                                wp.sendChat(chatDraft)
                                chatDraft = ""
                            }, kind = ButtonKind.Primary)
                        }
                    }
                }
            }
        }
    }

    if (showGuide) {
        WatchPartyGuideDialog(
            initialDontShow = controller.settings.watchPartyInstructionsDismissed,
            onDismiss = { dontShowAgain ->
                controller.updateSettings { it.copy(watchPartyInstructionsDismissed = dontShowAgain) }
                showGuide = false
            },
        )
    }

    wp.pendingPluginInstall?.let { pending ->
        ConfirmDialog(
            title = t.watchPartyInstallTitle,
            message = t.watchPartyInstallBody(pending.pluginName, pending.repoUrl),
            confirmLabel = t.watchPartyInstallConfirm,
            onConfirm = { wp.confirmPendingPluginInstall() },
            onDismiss = { wp.dismissPendingPluginInstall() },
        )
    }
}

@Composable
private fun CardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier
            .clip(shape)
            .background(SeyirColors.surface)
            .border(1.dp, SeyirColors.hairline, shape)
            .padding(20.dp),
    ) {
        content()
    }
}

@Composable
private fun WatchPartyGuideDialog(initialDontShow: Boolean, onDismiss: (Boolean) -> Unit) {
    val t = LocalStrings.current
    var dontShow by remember { mutableStateOf(initialDontShow) }
    Dialog(onDismissRequest = { onDismiss(dontShow) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            Modifier.width(520.dp)
                .shadow(32.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                .background(SeyirColors.surface)
                .border(1.dp, SeyirColors.hairline, shape)
                .padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Group, null, tint = SeyirColors.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(t.watchPartyGuideTitle, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(12.dp))
            Text(t.watchPartyGuideBody, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.textSecondary)
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { dontShow = !dontShow }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = dontShow,
                    onCheckedChange = { dontShow = it },
                    colors = CheckboxDefaults.colors(checkedColor = SeyirColors.accent, checkmarkColor = SeyirColors.onAccent),
                )
                Spacer(Modifier.width(6.dp))
                Text(t.watchPartyDontShowAgain, style = MaterialTheme.typography.bodyMedium, color = SeyirColors.text)
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SeyirButton(t.watchPartyGotIt, { onDismiss(dontShow) }, kind = ButtonKind.Primary)
            }
        }
    }
}
