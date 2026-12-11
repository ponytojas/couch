package dev.ponytojas.couch.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import dev.ponytojas.couch.gen.Tokens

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
    BasicText(
        text = text,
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
    )
}
