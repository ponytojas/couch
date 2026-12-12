package dev.ponytojas.couch.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as colorLerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import kotlin.math.roundToInt

private fun colorLerpF(a: Float, t: Float) = a + (1f - a) * t

private const val SCRIM_START = 0.7f
private val LEFT_CENTER = TransformOrigin(0f, 0.5f)
private const val EDIT_KEY = "couch:edit"
private const val LOOKAHEAD = 3
private const val KEEP_LEFT = 2

/**
 * The Top Shelf: content of the focused app, crossfading (expressive tier) when the app changes.
 */
@Composable
fun Shelf(state: HomeState) {
    // One crossfade for both: the edit header is just another target, so no nested layers.
    Crossfade(
        targetState = if (state.editing) EDIT_KEY else state.shelfPkg,
        animationSpec = tween(Tokens.Motion.expressive, easing = Tokens.Motion.expressiveEasing),
        label = "shelf",
    ) { pkg ->
        if (pkg == EDIT_KEY) {
            EditHeader()
        } else {
            val tile =
                if (pkg == state.shelfPkg) state.shelfTile
                else state.tiles.firstOrNull { it is Tile.App && it.app.pkg == pkg }
            ShelfContent(state, tile)
        }
    }
}

@Composable
private fun ShelfContent(state: HomeState, tile: Tile?) {
    val s = LocalScale.current
    val cards = state.cardsFor(tile)
    val name =
        when {
            state.safeMode -> stringResource(R.string.safe_mode_title)
            tile is Tile.App -> tile.app.label
            else -> stringResource(R.string.settings_label)
        }
    val cardTop =
        s.px(Tokens.Layout.shelfHeight - Tokens.Space.s4 - Metrics.cardLabelSlot - Metrics.cardH)
    val left = s.px(Tokens.Layout.safeX)
    Box(Modifier.fillMaxSize()) {
        ShelfHeader(name) {
            when {
                state.safeMode ->
                    CText(
                        stringResource(R.string.safe_mode_sub),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                else ->
                    CText(
                        stringResource(R.string.shelf_continue),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
            }
        }
        if (cards.isNotEmpty()) {
            Cards(state, cards, left, cardTop)
        } else {
            // Truly nothing to show: say so in the middle of the free shelf area.
            ShelfCentered(Tokens.Layout.safeY + Tokens.Space.s8 + Tokens.Type.xl) {
                CText(
                    stringResource(
                        if (tile is Tile.App) R.string.shelf_empty_app
                        else R.string.shelf_empty_settings
                    ),
                    Tokens.Type.md,
                    Tokens.Palette.textMuted,
                    align = TextAlign.Center,
                )
            }
        }
    }
}

/** Centres [content] in the shelf area between [top] and the feathered edge of the band. */
@Composable
private fun ShelfCentered(top: Float, content: @Composable () -> Unit) {
    val s = LocalScale.current
    Box(
        Modifier.offset { IntOffset(0, s.px(top).roundToInt()) }
            .fillMaxWidth()
            .height(s.dp(Tokens.Layout.shelfHeight - Tokens.Space.s12 - top)),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Title on the left keyline; [sub] is the line under it. */
@Composable
private fun ShelfHeader(title: String, sub: @Composable () -> Unit) {
    val s = LocalScale.current
    Column(
        Modifier.offset {
            IntOffset(
                s.px(Tokens.Layout.safeX).roundToInt(),
                s.px(Tokens.Layout.safeY + Tokens.Space.s8).roundToInt(),
            )
        }
    ) {
        CText(
            title,
            Tokens.Type.xl,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            display = true,
        )
        sub()
    }
}

/** Edit mode owns the shelf area: it names the mode and lists the keys, centred. */
@Composable
private fun EditHeader() {
    val s = LocalScale.current
    ShelfCentered(0f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CText(
                stringResource(R.string.edit_title),
                Tokens.Type.xl,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s8))) {
                Hint(
                    stringResource(R.string.edit_key_arrows),
                    stringResource(R.string.edit_do_move),
                )
                Hint(stringResource(R.string.edit_key_ok), stringResource(R.string.edit_do_save))
                Hint(stringResource(R.string.edit_key_menu), stringResource(R.string.edit_do_hide))
                Hint(
                    stringResource(R.string.edit_key_back),
                    stringResource(R.string.edit_do_cancel),
                )
            }
        }
    }
}

@Composable
private fun Hint(key: String, action: String) {
    val s = LocalScale.current
    Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s2))) {
        CText(key, Tokens.Type.sm, Tokens.Palette.text, weight = Tokens.Type.weight_medium)
        CText(action, Tokens.Type.sm, Tokens.Palette.textMuted)
    }
}

@Composable
private fun Cards(state: HomeState, cards: List<ShelfCard>, left: Float, top: Float) {
    val s = LocalScale.current
    val stride = s.px(Metrics.cardW + Tokens.Layout.tileGap)
    val idx = state.focus.shelfIndex
    val scrollX = remember { Animatable(0f) }
    val target = maxOf(idx - KEEP_LEFT, 0) * stride
    LaunchedEffect(target) {
        scrollX.animateTo(
            target,
            tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
        )
    }
    Box(Modifier.fillMaxSize().graphicsLayer { translationX = -scrollX.value }) {
        cards.forEachIndexed { i, card ->
            if (i in (idx - LOOKAHEAD)..(idx + LOOKAHEAD)) {
                val id =
                    when (card) {
                        is ShelfCard.Content -> card.item.id.toString()
                        is ShelfCard.Action -> card.action.name
                    }
                key(id) {
                    ShelfCardView(
                        card,
                        x = left + i * stride,
                        y = top,
                        focused = state.focus.zone == Zone.SHELF && idx == i,
                        first = i == 0,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfCardView(card: ShelfCard, x: Float, y: Float, focused: Boolean, first: Boolean) {
    val s = LocalScale.current
    val w = Metrics.cardW
    val h = Metrics.cardH
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(
                p,
                s,
                shape,
                rest = 1f,
                origin = if (first) LEFT_CENTER else TransformOrigin.Center,
            )
            .background(Tokens.Palette.surface)
            .drawWithContent {
                drawContent()
                // Same rest dim as the app tiles (towards black); full only on the focused card.
                if (p.value < 1f) {
                    drawRect(
                        Tokens.Palette.bg,
                        alpha = 1f - colorLerpF(Tokens.Layout.restDim, p.value),
                    )
                }
            }
    ) {
        when (card) {
            is ShelfCard.Content -> ContentCard(card, w, h)
            is ShelfCard.Action -> ActionCard(card, p, focused)
        }
    }
    // Same rule as the app tiles: the name appears only under the focused card.
    if (focused && card is ShelfCard.Content) {
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            a.animateTo(1f, tween(Tokens.Motion.fast, easing = Tokens.Motion.standardEasing))
        }
        Row(
            Modifier.offset {
                    IntOffset(
                        x.roundToInt(),
                        (y + s.px(h + Metrics.cardOverhang + Tokens.Space.s3)).roundToInt(),
                    )
                }
                .width(s.dp(if (first) w * Tokens.Motion.focusScale else w))
                .graphicsLayer { alpha = a.value },
            horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s3)),
        ) {
            CText(
                card.item.title,
                Tokens.Type.sm,
                Tokens.Palette.text,
                Modifier.weight(1f, fill = false),
                weight = Tokens.Type.weight_medium,
            )
            card.item.episodeLine?.let {
                CText(
                    it,
                    Tokens.Type.sm,
                    Tokens.Palette.textMuted,
                    Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

/** Art and the progress bar only; title and episode appear under the card when it has focus. */
@Composable
private fun BoxScope.ContentCard(card: ShelfCard.Content, w: Float, h: Float) {
    val s = LocalScale.current
    val item = card.item
    val art =
        rememberImage(
            item.artUri?.let { ImageSrc.Uri(it) },
            s.pxInt(w * Tokens.Motion.focusScale),
            s.pxInt(h * Tokens.Motion.focusScale),
        )
    if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    val progress = item.progress
    // Small scrim behind the bar so it reads on bright art; the empty track keeps every card on
    // the same baseline.
    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    SCRIM_START to Color.Transparent,
                    1f to Tokens.Palette.scrim,
                )
            )
    )
    val inset = s.dp(Tokens.Space.s4)
    val bar = RoundedCornerShape(s.dp(Tokens.Radius.full))
    Box(
        Modifier.align(Alignment.BottomStart)
            .padding(start = inset, end = inset, bottom = inset)
            .fillMaxWidth()
            .height(s.dp(Tokens.Layout.progressHeight))
            .background(Tokens.Palette.border, bar)
    ) {
        if (progress != null) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(Tokens.Palette.accent, bar)
            )
        }
    }
}

@Composable
private fun ActionCard(card: ShelfCard.Action, p: State<Float>, focused: Boolean) {
    val s = LocalScale.current
    // Lighter body on focus, copy centred; the hint follows where the focus is.
    Column(
        Modifier.fillMaxSize()
            .drawBehind {
                drawRect(
                    colorLerp(Tokens.Palette.surfaceRaised, Tokens.Palette.borderStrong, p.value)
                )
            }
            .padding(s.dp(Tokens.Space.s6)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CText(
            stringResource(card.title),
            Tokens.Type.md,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            maxLines = 2,
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
        CText(
            stringResource(if (focused) card.focusedText else card.text),
            Tokens.Type.sm,
            if (focused) Tokens.Palette.text else Tokens.Palette.textMuted,
            maxLines = 4,
            align = TextAlign.Center,
        )
    }
}
