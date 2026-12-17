package devuz.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.material3.Surface as M3Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.darkColorScheme as m3DarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil3.compose.AsyncImage

val LocalIsTv = compositionLocalOf { false }

internal fun Modifier.appleTvGlass(shape: Shape, elevated: Boolean = false): Modifier = this
    .shadow(if (elevated) 20.dp else 10.dp, shape)
    .clip(shape)
    .background(
        Brush.verticalGradient(
            0f to Color(if (elevated) 0xE224151A else 0xC61D1216),
            1f to Color(if (elevated) 0xEE120B0E else 0xD6120B0E),
        ),
    )
    .border(
        1.dp,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (elevated) 0.24f else 0.18f),
            1f to Color.White.copy(alpha = 0.08f),
        ),
        shape,
    )

object TvColors {
    val Background = Color(0xFF0E090B)
    val Surface = Color(0xFF181013)
    val SurfaceHigh = Color(0xFF23171B)
    val SurfaceHover = Color(0xFF2E1F25)
    val Outline = Color(0xFF452E37)
    val Hairline = Color(0x1EFFFFFF)
    val Text = Color(0xFFF6F4F5)
    val TextSecondary = Color(0xFFD1C7CB)
    val TextMuted = Color(0xFF97898F)
    val Accent = Color(0xFFE05263)
    val AccentHover = Color(0xFFEC6B7B)
    val OnAccent = Color(0xFFFFFFFF)
    val PrimarySurface = Color(0xFFF6F3F4)
    val OnPrimarySurface = Color(0xFF10090C)
    val Success = Color(0xFF4CC38A)
    val Danger = Color(0xFFFF7A70)
}

private val TvDarkScheme = darkColorScheme(
    primary = TvColors.Accent,
    onPrimary = TvColors.OnAccent,
    background = TvColors.Background,
    onBackground = TvColors.Text,
    surface = TvColors.Surface,
    onSurface = TvColors.Text,
    surfaceVariant = TvColors.SurfaceHigh,
    onSurfaceVariant = TvColors.TextMuted,
)

private val M3DarkScheme = m3DarkColorScheme(
    primary = TvColors.Accent,
    onPrimary = TvColors.OnAccent,
    background = TvColors.Background,
    onBackground = TvColors.Text,
    surface = TvColors.Surface,
    onSurface = TvColors.Text,
    surfaceVariant = TvColors.SurfaceHigh,
    onSurfaceVariant = TvColors.TextMuted,
)

@Composable
fun DevuzTvTheme(content: @Composable () -> Unit) {
    M3MaterialTheme(colorScheme = M3DarkScheme) {
        MaterialTheme(colorScheme = TvDarkScheme, content = content)
    }
}

@Composable
fun TvFocusButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    accent: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val isPrimary = !danger && (accent || selected)
    val container = when {
        danger -> Color(0xFF47181A)
        isPrimary -> TvColors.PrimarySurface
        else -> TvColors.SurfaceHigh
    }
    val focused = when {
        danger -> Color(0xFF6B2225)
        else -> Color.White
    }
    val containerText = when {
        !enabled -> TvColors.TextMuted
        isPrimary -> TvColors.OnPrimarySurface
        else -> TvColors.Text
    }
    val shape = if (danger) RoundedCornerShape(12.dp) else RoundedCornerShape(50)
    if (LocalIsTv.current) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = container,
                contentColor = containerText,
                focusedContainerColor = focused,
                focusedContentColor = if (danger) TvColors.Text else TvColors.OnPrimarySurface,
                pressedContainerColor = focused,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, if (isPrimary) Color.Transparent else TvColors.Hairline)),
                focusedBorder = Border(BorderStroke(2.5.dp, Color.White)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.045f),
        ) {
            Box(modifier = Modifier.padding(contentPadding), contentAlignment = Alignment.Center, content = content)
        }
    } else {
        M3Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            shape = shape,
            color = container,
            contentColor = containerText,
            border = if (isPrimary || danger) null else BorderStroke(1.dp, TvColors.Hairline),
        ) {
            CompositionLocalProvider(TvLocalContentColor provides containerText) {
                Box(modifier = Modifier.padding(contentPadding), contentAlignment = Alignment.Center, content = content)
            }
        }
    }
}

@Composable
fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current) {
        TvFocusButton(
            onClick = onClick,
            selected = selected,
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(label, fontSize = 13.sp, maxLines = 1)
        }
    } else {
        M3Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(50),
            color = if (selected) TvColors.PrimarySurface else TvColors.SurfaceHigh,
            contentColor = if (selected) TvColors.OnPrimarySurface else TvColors.TextSecondary,
            border = if (selected) null else BorderStroke(1.dp, TvColors.Hairline),
        ) {
            Text(
                text = label,
                color = if (selected) TvColors.OnPrimarySurface else TvColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
fun SlimTabBar(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelect(idx) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = label,
                        color = if (active) TvColors.Text else TvColors.TextMuted,
                        fontSize = 15.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .width(32.dp)
                            .height(2.5.dp)
                            .background(if (active) TvColors.Accent else Color.Transparent, RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        HorizontalDivider(color = TvColors.Hairline)
    }
}

@Composable
fun SettingSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            color = TvColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(TvColors.Surface),
            content = content,
        )
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = TvColors.TextMuted, fontSize = 12.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = TvColors.OnAccent,
                    checkedTrackColor = TvColors.Accent,
                    uncheckedThumbColor = TvColors.TextMuted,
                    uncheckedTrackColor = TvColors.SurfaceHigh,
                    uncheckedBorderColor = TvColors.Outline,
                ),
            )
        }
    }
    if (LocalIsTv.current) {
        Surface(
            onClick = onToggle,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = TvColors.SurfaceHigh,
            ),
        ) { rowContent() }
    } else {
        Box(modifier = Modifier.fillMaxWidth().clickable { onToggle() }) { rowContent() }
    }
}

@Composable
fun SettingActionRow(
    title: String,
    subtitle: String,
    badge: String? = null,
    accent: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    color = if (!enabled) TvColors.TextMuted else if (accent) TvColors.AccentHover else TvColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(subtitle, color = TvColors.TextMuted, fontSize = 12.sp)
            }
            badge?.let {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (accent) TvColors.Accent else TvColors.SurfaceHigh)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(it, color = if (accent) TvColors.OnAccent else TvColors.TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (LocalIsTv.current) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                focusedContainerColor = TvColors.SurfaceHigh,
            ),
        ) { rowContent() }
    } else {
        Box(modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick() }) { rowContent() }
    }
}

@Composable
fun TvPosterCard(
    title: String,
    posterUrl: String?,
    subtitle: String? = null,
    progress: Float? = null,
    width: Dp? = null,
    onClick: () -> Unit,
) {
    val isTv = LocalIsTv.current
    val resolvedModifier = if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()
    Column(modifier = resolvedModifier) {
        val cardContent: @Composable () -> Unit = {
            Box(modifier = Modifier.fillMaxSize().background(TvColors.Surface)) {
                if (!posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
                        Text(title, color = TvColors.TextMuted, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (progress != null && progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color(0x55FFFFFF)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                                .height(3.dp)
                                .background(Color.White),
                        )
                    }
                }
            }
        }
        val cardShape = RoundedCornerShape(14.dp)
        if (isTv) {
            Surface(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                shape = ClickableSurfaceDefaults.shape(cardShape),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = TvColors.Surface,
                    focusedContainerColor = TvColors.SurfaceHigh,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, TvColors.Hairline)),
                    focusedBorder = Border(BorderStroke(2.5.dp, Color.White)),
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.055f),
            ) { cardContent() }
        } else {
            M3Surface(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                shape = cardShape,
                color = TvColors.Surface,
                border = BorderStroke(1.dp, TvColors.Hairline),
            ) { cardContent() }
        }
        Text(
            text = title,
            color = TvColors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = TvColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
