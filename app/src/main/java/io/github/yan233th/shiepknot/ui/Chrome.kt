package io.github.yan233th.shiepknot.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Stroke-first dimensions from [docs/DESIGN.md]. Prefer these over one-off magic numbers.
 */
object ShiepDimens {
    val stroke: Dp = 1.dp
    val panelRadius: Dp = 12.dp
    val controlRadius: Dp = 8.dp
    val wellRadius: Dp = 8.dp
    val wellRadiusSmall: Dp = 6.dp
    val actionHeight: Dp = 44.dp
    val iconWellSize: Dp = 36.dp
    val shortcutWellSize: Dp = 28.dp
}

val ShiepPanelShape: Shape
    get() = RoundedCornerShape(ShiepDimens.panelRadius)

val ShiepControlShape: Shape
    get() = RoundedCornerShape(ShiepDimens.controlRadius)

/**
 * Framed surface: quiet fill + 1.dp stroke. Structure first; color is secondary.
 */
@Composable
fun FramedPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = ShiepPanelShape,
        color = color,
        contentColor = contentColor,
        border = BorderStroke(ShiepDimens.stroke, borderColor),
        content = content,
    )
}

/**
 * Square icon well: light fill + stroke (not a floating tinted glyph).
 */
@Composable
fun IconWell(
    modifier: Modifier = Modifier,
    size: Dp = ShiepDimens.iconWellSize,
    radius: Dp = ShiepDimens.wellRadius,
    fill: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    border: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(fill)
            .border(BorderStroke(ShiepDimens.stroke, border), shape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * Page-local large title. Lives inside each tab (not the shell Scaffold) so
 * switching to the full-bleed Logs tab does not collapse shared top padding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DestinationHeader(title: String) {
    LargeTopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        // Status-bar inset is applied by the page via Scaffold contentPadding.
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    )
}
