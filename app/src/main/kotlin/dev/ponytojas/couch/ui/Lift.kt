package dev.ponytojas.couch.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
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

private val ZERO: () -> Float = { 0f }
private val ONE: () -> Float = { 1f }

/**
 * Focus as a physical lift: scale to focusScale, shadow.focus, full brightness; unfocused objects
 * sit flat at [rest] brightness. [origin] keeps the left tile column inside the keyline, [boost]
 * adds lift (edit mode) and [fade] multiplies opacity (grid edges). Only transforms and alpha are
 * touched, never layout.
 */
fun Modifier.lift(
    progress: State<Float>,
    scale: Scale,
    shape: Shape,
    rest: Float = Tokens.Layout.restDim,
    origin: TransformOrigin = TransformOrigin.Center,
    boost: () -> Float = ZERO,
    fade: () -> Float = ONE,
) = graphicsLayer {
    val p = progress.value
    val s = lerp(1f, Tokens.Motion.focusScale + boost(), p)
    scaleX = s
    scaleY = s
    transformOrigin = origin
    alpha = lerp(rest, 1f, p) * fade()
    compositingStrategy = CompositingStrategy.ModulateAlpha
    if (p > 0f) {
        shadowElevation = p * scale.px(Tokens.Shadow.focus.blur / 2f)
        ambientShadowColor = Tokens.Shadow.focus.color
        spotShadowColor = Tokens.Shadow.focus.color
    }
    this.shape = shape
    clip = shape != RectangleShape
}
