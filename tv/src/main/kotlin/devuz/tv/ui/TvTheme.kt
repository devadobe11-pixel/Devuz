package devuz.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.material3.Surface as M3Surface
import androidx.compose.material3.darkColorScheme as m3DarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

object TvColors {
    val Background = Color(0xFF0B0B0E)
    val Surface = Color(0xFF151519)
    val SurfaceHigh = Color(0xFF1F1F25)
    val SurfaceHover = Color(0xFF282830)
    val Outline = Color(0xFF32323B)
    val Text = Color(0xFFF3F2F5)
    val TextSecondary = Color(0xFFC4C4CC)
    val TextMuted = Color(0xFF8C8D97)
    val Accent = Color(0xFFB83236)
    val AccentHover = Color(0xFFCC3B40)
    val OnAccent = Color(0xFFFAF7F5)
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
    val container = when {
        danger -> Color(0xFF47181A)
        accent || selected -> TvColors.Accent
        else -> TvColors.SurfaceHigh
    }
    val focused = when {
        danger -> Color(0xFF6B2225)
        else -> TvColors.AccentHover
    }
    if (LocalIsTv.current) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = container,
                contentColor = TvColors.OnAccent,
                focusedContainerColor = focused,
                focusedContentColor = TvColors.OnAccent,
                pressedContainerColor = focused,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, if (selected) TvColors.Accent else TvColors.Outline)),
                focusedBorder = Border(BorderStroke(2.5.dp, TvColors.Text)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
        ) {
            Box(modifier = Modifier.padding(contentPadding), contentAlignment = Alignment.Center, content = content)
        }
    } else {
        val textColor = if (enabled) TvColors.OnAccent else TvColors.TextMuted
        M3Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            shape = RoundedCornerShape(10.dp),
            color = container,
            contentColor = textColor,
            border = BorderStroke(1.dp, if (selected) TvColors.Accent else TvColors.Outline),
        ) {
            CompositionLocalProvider(TvLocalContentColor provides textColor) {
                Box(modifier = Modifier.padding(contentPadding), contentAlignment = Alignment.Center, content = content)
            }
        }
    }
}

@Composable
fun TvPosterCard(
    title: String,
    posterUrl: String?,
    subtitle: String? = null,
    progress: Float? = null,
    width: Dp = 152.dp,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.width(width)) {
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
                        Text(title, color = TvColors.TextMuted, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (progress != null && progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Color(0xAA000000))
                            .padding(vertical = 2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                                .background(TvColors.Accent)
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (LocalIsTv.current) {
            Surface(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = TvColors.Surface,
                    focusedContainerColor = TvColors.SurfaceHigh,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, TvColors.Outline)),
                    focusedBorder = Border(BorderStroke(3.dp, TvColors.Accent)),
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
            ) { cardContent() }
        } else {
            M3Surface(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
                shape = RoundedCornerShape(10.dp),
                color = TvColors.Surface,
                border = BorderStroke(1.dp, TvColors.Outline),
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
