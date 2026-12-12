package dev.ponytojas.couch.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import dev.ponytojas.couch.gen.Tokens

private const val ELLIPSIS = "\u2026"

/** Text sized from the type scale (canvas px) through the single [Scale] helper. */
@Composable
fun CText(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: Int = Tokens.Type.weight_regular,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    display: Boolean = false,
) {
    val s = LocalScale.current
    // Truncation cuts the text and appends the ellipsis ourselves so no space precedes it.
    var shown by remember(text) { mutableStateOf(text) }
    BasicText(
        text = shown,
        modifier = modifier,
        style =
            TextStyle(
                color = color,
                fontSize = s.sp(size),
                fontWeight = FontWeight(weight),
                lineHeight =
                    s.sp(
                        size *
                            if (display) Tokens.Type.lineHeight_display
                            else Tokens.Type.lineHeight_tight
                    ),
                letterSpacing =
                    (if (display) Tokens.Type.tracking_display else Tokens.Type.tracking_normal).em,
                textAlign = align,
            ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { r ->
            if (r.hasVisualOverflow && shown == text) {
                val end = r.getLineEnd(r.lineCount - 1, visibleEnd = true)
                shown = text.substring(0, end).trimEnd() + ELLIPSIS
            }
        },
    )
}
