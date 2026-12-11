package dev.ponytojas.couch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Design canvas width the style tokens are authored on. */
private const val CANVAS_WIDTH = 1920f

/**
 * The one place where token px (1920x1080 canvas) become device units: dp = canvas px x (screen
 * width in dp / 1920), so the result is right whatever density override the TV uses.
 */
@Immutable
class Scale(private val dpPerPx: Float, private val density: Float) {
    fun dp(px: Float): Dp = (px * dpPerPx).dp

    fun sp(px: Float): TextUnit = (px * dpPerPx).sp

    /** Physical pixels, for layout offsets and bitmap sizes. */
    fun px(px: Float): Float = px * dpPerPx * density

    fun pxInt(px: Float): Int = Math.round(px(px))
}

val LocalScale = compositionLocalOf { Scale(1f, 1f) }

@Composable
fun ProvideScale(content: @Composable () -> Unit) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val density = LocalDensity.current.density
    val scale = remember(widthDp, density) { Scale(widthDp / CANVAS_WIDTH, density) }
    CompositionLocalProvider(LocalScale provides scale, content = content)
}
