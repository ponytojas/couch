package dev.ponytojas.couch.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import kotlin.math.roundToInt

private const val SCRIM_START = 0.35f
private const val SCRIM_END = 0.9f
private const val LOOKAHEAD = 3
private const val KEEP_LEFT = 2

/**
 * The Top Shelf: content of the focused app, crossfading (expressive tier) when the app changes.
 */
@Composable
fun Shelf(state: HomeState) {
    Crossfade(
        targetState = state.shelfPkg,
        animationSpec = tween(Tokens.Motion.expressive, easing = Tokens.Motion.expressiveEasing),
        label = "shelf",
    ) { pkg ->
        val tile =
            if (pkg == state.shelfPkg) state.shelfTile
            else state.tiles.firstOrNull { it is Tile.App && it.app.pkg == pkg }
        ShelfContent(state, tile)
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
    val cardTop = s.px(Tokens.Layout.shelfHeight - Tokens.Space.s12 - Tokens.Layout.tileCard.h)
    val left = s.px(Tokens.Layout.safeX)
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.offset {
                IntOffset(
                    left.roundToInt(),
                    s.px(Tokens.Layout.safeY + Tokens.Space.s8).roundToInt(),
                )
            }
        ) {
            CText(
                name,
                Tokens.Type.xl,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            val sub =
                when {
                    state.safeMode -> "Running without providers or network"
                    cards.isNotEmpty() -> "Continue watching"
                    else -> null
                }
            if (sub != null) CText(sub, Tokens.Type.sm, Tokens.Palette.textMuted)
        }
        if (cards.isEmpty()) {
            Fallback(tile, left, cardTop)
        } else {
            Cards(state, cards, left, cardTop)
        }
    }
}

@Composable
private fun Fallback(tile: Tile?, left: Float, top: Float) {
    val s = LocalScale.current
    val w = Tokens.Layout.tileCard.w
    val h = Tokens.Layout.tileCard.h
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    Box(
        Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .background(Tokens.Palette.surface, shape)
            .graphicsLayer {
                this.shape = shape
                clip = true
            }
    ) {
        if (tile is Tile.App) {
            val bmp = rememberImage(ImageSrc.App(tile.app.component), s.pxInt(w), s.pxInt(h))
            if (bmp != null)
                Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
    Box(
        Modifier.offset {
                IntOffset(
                    (left + s.px(w + Tokens.Layout.tileGap)).roundToInt(),
                    top.roundToInt(),
                )
            }
            .size(s.dp(w * 2f), s.dp(h)),
        contentAlignment = Alignment.CenterStart,
    ) {
        CText(
            if (tile is Tile.App) "Nothing to continue here yet."
            else "Hidden apps and launcher options.",
            Tokens.Type.md,
            Tokens.Palette.textMuted,
            maxLines = 2,
        )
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
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfCardView(card: ShelfCard, x: Float, y: Float, focused: Boolean) {
    val s = LocalScale.current
    val w = Tokens.Layout.tileCard.w
    val h = Tokens.Layout.tileCard.h
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(p, s, shape)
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
    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    SCRIM_START to Color.Transparent,
                    1f to Tokens.Palette.bg.copy(alpha = SCRIM_END),
                )
            )
    )
    Column(
        Modifier.align(Alignment.BottomStart)
            .padding(
                start = s.dp(Tokens.Space.s4),
                end = s.dp(Tokens.Space.s4),
                bottom = s.dp(Tokens.Space.s4 + Tokens.Layout.progressHeight),
            )
    ) {
        CText(item.title, Tokens.Type.md, Tokens.Palette.text, weight = Tokens.Type.weight_bold)
        item.episodeLine?.let { CText(it, Tokens.Type.sm, Tokens.Palette.textMuted) }
    }
    item.progress?.let { progress ->
        Box(
            Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .size(s.dp(w), s.dp(Tokens.Layout.progressHeight))
                .background(Tokens.Palette.borderStrong)
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(Tokens.Palette.accent))
        }
    }
}

@Composable
private fun ActionCard(card: ShelfCard.Action) {
    val s = LocalScale.current
    Column(Modifier.fillMaxSize().padding(s.dp(Tokens.Space.s6))) {
        CText(card.title, Tokens.Type.md, Tokens.Palette.text, weight = Tokens.Type.weight_bold)
        CText(card.text, Tokens.Type.sm, Tokens.Palette.textMuted, maxLines = 5)
    }
}
