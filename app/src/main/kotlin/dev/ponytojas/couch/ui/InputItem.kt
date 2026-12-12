package dev.ponytojas.couch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.ponytojas.couch.core.InputKind
import dev.ponytojas.couch.gen.Tokens

/** Alpha of a name whose input has nothing plugged in. */
private const val NO_SIGNAL_ALPHA = 0.5f

/** Sweep of each antenna wave, degrees. */
private const val ARC = 80f

/**
 * One TV input in a list: accent mark when selected, its icon, its name and, at the right end, a
 * short muted note ([trailing]: "Sin señal", "En espera", "Oculta"). [dim] fades an input with
 * nothing plugged in; the note says why.
 */
@Composable
internal fun InputItem(
    name: String,
    kind: InputKind,
    selected: Boolean,
    trailing: String? = null,
    dim: Boolean = false,
    note: String? = null,
) {
    val s = LocalScale.current
    val ink = if (selected) Tokens.Palette.text else Tokens.Palette.textMuted
    val fade = if (dim) NO_SIGNAL_ALPHA else 1f
    Row(
        Modifier.fillMaxWidth()
            .height(s.dp(Tokens.Space.s16))
            .background(
                if (selected) Tokens.Palette.surfaceRaised
                else Tokens.Palette.surface.copy(alpha = 0f),
                RoundedCornerShape(s.dp(Tokens.Radius.md)),
            )
            .padding(horizontal = s.dp(Tokens.Space.s6)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(s.dp(Tokens.Space.s3))
                .background(
                    if (selected) Tokens.Palette.accent
                    else Tokens.Palette.surface.copy(alpha = 0f),
                    RoundedCornerShape(s.dp(Tokens.Radius.full)),
                )
        )
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        InputIcon(kind, ink.copy(alpha = ink.alpha * fade))
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        CText(
            name,
            Tokens.Type.md,
            ink.copy(alpha = ink.alpha * fade),
            weight = if (selected) Tokens.Type.weight_medium else Tokens.Type.weight_regular,
            modifier = Modifier.weight(1f, fill = trailing != null && note == null),
        )
        if (note != null) {
            Spacer(Modifier.width(s.dp(Tokens.Space.s2)))
            CText(note, Tokens.Type.sm, Tokens.Palette.textMuted)
        }
        if (trailing != null) {
            if (note != null) Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(s.dp(Tokens.Space.s3)))
            CText(trailing, Tokens.Type.sm, Tokens.Palette.textMuted)
        }
    }
}

/**
 * The input's glyph, drawn as strokes of one weight: a plug (HDMI), an antenna (Live TV), a jack.
 */
@Composable
internal fun InputIcon(
    kind: InputKind,
    color: Color,
    size: Float = Tokens.Space.s8,
) {
    val s = LocalScale.current
    Canvas(Modifier.size(s.dp(size))) {
        val stroke =
            Stroke(
                width = s.px(Tokens.Border.thick * 1.5f),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )
        when (kind) {
            InputKind.HDMI -> hdmi(color, stroke)
            InputKind.LIVE_TV -> antenna(color, stroke)
            InputKind.OTHER -> jack(color, stroke)
        }
    }
}

private fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.height * y)

private fun DrawScope.hdmi(color: Color, stroke: Stroke) {
    val body =
        Path().apply {
            moveTo(size.width * 0.12f, size.height * 0.26f)
            lineTo(size.width * 0.88f, size.height * 0.26f)
            lineTo(size.width * 0.88f, size.height * 0.56f)
            lineTo(size.width * 0.72f, size.height * 0.76f)
            lineTo(size.width * 0.28f, size.height * 0.76f)
            lineTo(size.width * 0.12f, size.height * 0.56f)
            close()
        }
    drawPath(body, color, style = stroke)
    for (x in listOf(0.34f, 0.5f, 0.66f)) {
        drawLine(color, at(x, 0.4f), at(x, 0.54f), stroke.width, StrokeCap.Round)
    }
}

private fun DrawScope.antenna(color: Color, stroke: Stroke) {
    drawLine(color, at(0.5f, 0.46f), at(0.5f, 0.86f), stroke.width, StrokeCap.Round)
    drawLine(color, at(0.5f, 0.6f), at(0.3f, 0.86f), stroke.width, StrokeCap.Round)
    drawLine(color, at(0.5f, 0.6f), at(0.7f, 0.86f), stroke.width, StrokeCap.Round)
    drawCircle(color, size.width * 0.07f, at(0.5f, 0.36f))
    val c = at(0.5f, 0.36f)
    for (r in listOf(0.2f, 0.36f)) {
        val d = size.width * r
        for (start in listOf(-ARC / 2f, 180f - ARC / 2f)) {
            drawArc(
                color,
                startAngle = start,
                sweepAngle = ARC,
                useCenter = false,
                topLeft = Offset(c.x - d, c.y - d),
                size = Size(d * 2f, d * 2f),
                style = stroke,
            )
        }
    }
}

private fun DrawScope.jack(color: Color, stroke: Stroke) {
    drawCircle(color, size.width * 0.34f, at(0.5f, 0.5f), style = stroke)
    drawCircle(color, size.width * 0.08f, at(0.5f, 0.5f))
}
