package dev.ponytojas.couch.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import dev.ponytojas.couch.gen.Tokens

/** 0..1 focus progress, animated with the fast duration and standard easing. */
@Composable
fun focusProgress(focused: Boolean): State<Float> =
    animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(Tokens.Motion.fast, easing = Tokens.Motion.standardEasing),
        label = "focus",
    )

private val ONE: () -> Float = { 1f }
private val ZERO: () -> Float = { 0f }

/**
 * Focus as a physical lift: scale to focusScale and shadow.focus; unfocused objects sit flat at
 * full brightness (never dimmed). [origin] is the scale anchor and [fade] multiplies opacity (grid
 * top edge). Only transforms and alpha are touched, never layout.
 */
fun Modifier.lift(
    progress: State<Float>,
    scale: Scale,
    shape: Shape,
    origin: TransformOrigin = TransformOrigin.Center,
    fade: () -> Float = ONE,
    tilt: () -> Float = ZERO,
) = graphicsLayer {
    val p = progress.value
    val s = lerp(1f, Tokens.Motion.focusScale, p)
    scaleX = s
    scaleY = s
    transformOrigin = origin
    rotationZ = tilt()
    alpha = fade()
    compositingStrategy = CompositingStrategy.ModulateAlpha
    if (p > 0f) {
        shadowElevation = p * scale.px(Tokens.Shadow.focus.blur / 2f)
        ambientShadowColor = Tokens.Shadow.focus.color
        spotShadowColor = Tokens.Shadow.focus.color
    }
    this.shape = shape
    clip = shape != RectangleShape
}

private const val SHEEN_ALPHA = 0.34f

/** Share of the rim's alpha an icon keeps at rest (glassEdge 0.16 x 0.5 = 0.08). */
private const val REST_RIM = 0.5f
private const val SHEEN_REACH_X = 0.55f
private const val SHEEN_REACH_Y = 0.75f

/**
 * The soft diagonal specular sheen of a focused object: white, fading out over its upper part.
 * Drawn inside the object's own clip, so it follows its corners.
 */
fun DrawScope.drawFocusSheen(progress: Float) {
    if (progress <= 0f) return
    drawRect(
        Brush.linearGradient(
            0f to Tokens.Palette.focus.copy(alpha = SHEEN_ALPHA),
            1f to Tokens.Palette.focus.copy(alpha = 0f),
            start = Offset.Zero,
            end = Offset(size.width * SHEEN_REACH_X, size.height * SHEEN_REACH_Y),
        ),
        alpha = progress,
    )
}

/**
 * A faint light rim (glassEdge, hairline) so a dark icon's edge reads on dark glass: half strength
 * at rest, full when it is focused.
 */
fun DrawScope.drawIconRim(progress: Float, scale: Scale, radius: Float) {
    val w = scale.px(Tokens.Border.thin)
    drawRoundRect(
        Tokens.Palette.glassEdge,
        topLeft = Offset(w / 2f, w / 2f),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius - w / 2f),
        style = Stroke(w),
        alpha = lerp(REST_RIM, 1f, progress),
    )
}
