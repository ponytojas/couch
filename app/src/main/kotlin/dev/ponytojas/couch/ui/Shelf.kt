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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import kotlin.math.roundToInt

private const val SCRIM_START = 0.3f
private const val SCRIM_FULL = 0.75f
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
            state.safeMode -> "Safe mode"
            tile is Tile.App -> tile.app.label
            else -> "Settings"
        }
    val cardTop = s.px(Tokens.Layout.shelfHeight - Tokens.Space.s20 - Tokens.Layout.tileCard.h)
    val left = s.px(Tokens.Layout.safeX)
    Box(Modifier.fillMaxSize()) {
        ShelfHeader(name) {
            when {
                state.safeMode ->
                    CText(
                        "Running without providers or network",
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                cards.isNotEmpty() ->
                    CText("Continue watching", Tokens.Type.sm, Tokens.Palette.textMuted)
                else ->
                    CText(
                        if (tile is Tile.App) "Nothing to continue here yet."
                        else "Hidden apps and launcher options.",
                        Tokens.Type.md,
                        Tokens.Palette.textMuted,
                    )
            }
        }
        if (cards.isNotEmpty()) Cards(state, cards, left, cardTop)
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

/** Edit mode owns the shelf area: it names the mode and lists the keys, instead of app content. */
@Composable
private fun EditHeader() {
    val s = LocalScale.current
    ShelfHeader("Arrange apps") {
        Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s8))) {
            Hint("Arrows", "move")
            Hint("OK", "save")
            Hint("Menu", "hide")
            Hint("Back", "cancel")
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
    val stride = s.px(Tokens.Layout.tileCard.w + Tokens.Layout.tileGap)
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
    val w = Tokens.Layout.tileCard.w
    val h = Tokens.Layout.tileCard.h
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(p, s, shape, origin = if (first) LEFT_CENTER else TransformOrigin.Center)
            .background(Tokens.Palette.surface)
    ) {
        when (card) {
            is ShelfCard.Content -> ContentCard(card, w, h)
            is ShelfCard.Action -> ActionCard(card)
        }
    }
}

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
    // Bottom scrim (token) so the title and episode line read over any art.
    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    SCRIM_START to Color.Transparent,
                    SCRIM_FULL to Tokens.Palette.scrim,
                    1f to Tokens.Palette.scrim,
                )
            )
    )
    val progress = item.progress
    val inset = s.dp(Tokens.Space.s4)
    Column(
        Modifier.align(Alignment.BottomStart)
            .padding(
                start = inset,
                end = inset,
                bottom =
                    s.dp(
                        Tokens.Space.s4 +
                            if (progress != null) Tokens.Layout.progressHeight + Tokens.Space.s3
                            else 0f
                    ),
            )
    ) {
        CText(item.title, Tokens.Type.md, Tokens.Palette.text, weight = Tokens.Type.weight_bold)
        item.episodeLine?.let { CText(it, Tokens.Type.sm, Tokens.Palette.text) }
    }
    if (progress != null) {
        val bar = RoundedCornerShape(s.dp(Tokens.Radius.full))
        Box(
            Modifier.align(Alignment.BottomStart)
                .padding(start = inset, end = inset, bottom = inset)
                .fillMaxWidth()
                .height(s.dp(Tokens.Layout.progressHeight))
                .background(Tokens.Palette.borderStrong, bar)
        ) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(Tokens.Palette.accent, bar)
            )
        }
    }
}

@Composable
private fun ActionCard(card: ShelfCard.Action) {
    val s = LocalScale.current
    Column(
        Modifier.fillMaxSize()
            .background(Tokens.Palette.surfaceRaised)
            .padding(s.dp(Tokens.Space.s6))
    ) {
        CText(
            card.title,
            Tokens.Type.md,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            maxLines = 2,
        )
        CText(card.text, Tokens.Type.sm, Tokens.Palette.textMuted, maxLines = 4)
    }
}
