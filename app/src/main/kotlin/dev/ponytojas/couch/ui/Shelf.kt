package dev.ponytojas.couch.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import kotlin.math.roundToInt

private const val SCRIM_START = 0.7f
/** Cards across the width from the keyline (the next one peeks in at the edge). */
private const val VISIBLE_CARDS = 4
private const val KEEP_LEFT = 2
private const val STAGGER_FRAMES = 3

/** Width of the title block (canvas px): clear of the clock pill, two lines of the title. */
private const val TITLE_WIDTH = 1100f
private const val TITLE_LINES = 2

/** What heads the screen: the item's title and one metadata line, or the edit-mode header. */
private data class Heading(val title: String, val meta: String?, val edit: Boolean = false)

/**
 * The Top Shelf: the title block top-left and the Continue Watching cards just above the dock. The
 * full-bleed art behind them is drawn by the home screen.
 */
@Composable
fun Shelf(state: HomeState) {
    val tile = state.shelfTile
    val item = state.heroItem
    val settings = stringResource(R.string.settings_label)
    val settingsSub = stringResource(R.string.shelf_empty_settings)
    val safe = stringResource(R.string.safe_mode_title)
    val safeSub = stringResource(R.string.safe_mode_sub)
    val edit = stringResource(R.string.edit_title)
    val heading =
        when {
            state.editing -> Heading(edit, null, edit = true)
            state.safeMode -> Heading(safe, safeSub)
            item != null -> Heading(item.title, item.episodeLine)
            tile is Tile.App -> Heading(tile.app.label, null)
            else -> Heading(settings, settingsSub)
        }
    val s = LocalScale.current
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.offset {
                    IntOffset(
                        s.px(Tokens.Layout.safeX).roundToInt(),
                        s.px(Tokens.Layout.safeY).roundToInt(),
                    )
                }
                .width(s.dp(TITLE_WIDTH))
        ) {
            // A new heading fades in (alpha only); the old one is replaced at once. A real
            // crossfade would keep two text blocks and an offscreen layer alive per key press.
            val fade = remember { Animatable(1f) }
            LaunchedEffect(heading) {
                fade.snapTo(0f)
                fade.animateTo(
                    1f,
                    tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                )
            }
            Box(
                Modifier.graphicsLayer {
                    alpha = fade.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            ) {
                if (heading.edit) EditHeader() else TitleBlock(heading)
            }
        }
        if (!state.editing) {
            val cards = state.cardsFor(tile)
            if (cards.isNotEmpty()) key(state.shelfPkg) { Cards(state, cards) }
        }
    }
}

/**
 * The item's title (2xl bold) and one metadata line (sm); no box, the art's gradient carries it.
 */
@Composable
private fun TitleBlock(h: Heading) {
    val s = LocalScale.current
    Column {
        CText(
            h.title,
            Tokens.Type.x2xl,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            maxLines = TITLE_LINES,
            display = true,
        )
        h.meta?.let {
            Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
            CText(it, Tokens.Type.sm, Tokens.Palette.text)
        }
    }
}

/** Edit mode names itself where the title goes and lists the keys under it. */
@Composable
private fun EditHeader() {
    val s = LocalScale.current
    Column {
        CText(
            stringResource(R.string.edit_title),
            Tokens.Type.x2xl,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            display = true,
        )
        Spacer(Modifier.height(s.dp(Tokens.Space.s3)))
        Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s8))) {
            Hint(stringResource(R.string.edit_key_arrows), stringResource(R.string.edit_do_move))
            Hint(stringResource(R.string.edit_key_ok), stringResource(R.string.edit_do_save))
            Hint(stringResource(R.string.edit_key_menu), stringResource(R.string.edit_do_hide))
            Hint(stringResource(R.string.edit_key_back), stringResource(R.string.edit_do_cancel))
        }
    }
}

@Composable
private fun Hint(key: String, action: String) {
    val s = LocalScale.current
    Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s2))) {
        CText(key, Tokens.Type.sm, Tokens.Palette.text, weight = Tokens.Type.weight_medium)
        CText(action, Tokens.Type.sm, Tokens.Palette.text)
    }
}

@Composable
private fun Cards(state: HomeState, cards: List<ShelfCard>) {
    val s = LocalScale.current
    val left = s.px(Metrics.gridLeft)
    val top = s.px(Metrics.cardTop)
    val stride = s.px(Metrics.cardW + Tokens.Layout.tileGap)
    val idx = state.focus.shelfIndex
    val art = (state.shelfTile as? Tile.App)?.app?.component?.let { ImageSrc.App(it) }
    val scrollX = remember { Animatable(0f) }
    // The cards appear one frame-burst apart instead of all in the frame the shelf changes, so a
    // key press that lands on a busy shelf never composes and decodes five cards at once.
    var composed by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (composed < VISIBLE_CARDS + 1) {
            repeat(STAGGER_FRAMES) { withFrameNanos {} }
            composed++
        }
    }
    val first = maxOf(idx - KEEP_LEFT, 0)
    val target = first * stride
    LaunchedEffect(target) {
        scrollX.animateTo(
            target,
            tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
        )
    }
    Box(Modifier.fillMaxSize().graphicsLayer { translationX = -scrollX.value }) {
        cards.forEachIndexed { i, card ->
            // Only the cards that show are composed (and decoded): the scroll window plus one.
            if (i in (first - 1)..(first + VISIBLE_CARDS) && (i - first) < composed) {
                val id =
                    when (card) {
                        is ShelfCard.Content -> card.item.id.toString()
                        is ShelfCard.Action -> card.action.name
                    }
                key(id) {
                    ShelfCardView(
                        card,
                        art = art,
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
private fun ShelfCardView(
    card: ShelfCard,
    art: ImageSrc?,
    x: Float,
    y: Float,
    focused: Boolean,
) {
    val s = LocalScale.current
    val w = Metrics.cardW
    val h = Metrics.cardH
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(p, s, shape)
            .background(Tokens.Palette.surface)
            .drawWithContent {
                drawContent()
                drawFocusSheen(p.value)
            }
    ) {
        when (card) {
            is ShelfCard.Content -> ContentCard(card, w, h)
            is ShelfCard.Action -> ActionCard(card, art, w, h, focused)
        }
    }
}

/**
 * Art, a small scrim and the progress bar, drawn by one canvas (one node per card); the title lives
 * top-left, so the card carries no text. The art is decoded at the card's own size.
 */
@Composable
private fun ContentCard(card: ShelfCard.Content, w: Float, h: Float) {
    val s = LocalScale.current
    val item = card.item
    val art = rememberImage(item.artUri?.let { ImageSrc.Uri(it) }, s.pxInt(w), s.pxInt(h))
    val progress = item.progress
    Canvas(Modifier.fillMaxSize()) {
        art?.let {
            drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
        }
        // Small scrim behind the bar so it reads on bright art; the empty track keeps every card
        // on the same baseline.
        val from = size.height * SCRIM_START
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                1f to Tokens.Palette.scrim,
                startY = from,
                endY = size.height,
            ),
            topLeft = Offset(0f, from),
            size = Size(size.width, size.height - from),
        )
        val inset = s.px(Tokens.Space.s4)
        val bar = s.px(Tokens.Layout.progressHeight)
        val trackW = size.width - 2 * inset
        val y = size.height - inset - bar
        val round = CornerRadius(bar / 2f)
        drawRoundRect(Tokens.Palette.border, Offset(inset, y), Size(trackW, bar), round)
        if (progress != null) {
            drawRoundRect(
                Tokens.Palette.accent,
                Offset(inset, y),
                Size(trackW * progress, bar),
                round,
            )
        }
    }
}

/**
 * A card that asks for something, built like a Continue Watching card: the app's banner is the
 * picture, one left-aligned line (sm) sits on a local gradient along the bottom. The line says what
 * the card is at rest and what pressing it does while it has focus.
 */
@Composable
private fun ActionCard(
    card: ShelfCard.Action,
    art: ImageSrc?,
    w: Float,
    h: Float,
    focused: Boolean,
) {
    val s = LocalScale.current
    val banner = rememberImage(art, s.pxInt(w), s.pxInt(h))
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Tokens.Palette.surfaceRaised)
            banner?.let {
                drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
            val from = size.height * ACTION_SCRIM_START
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Tokens.Palette.bg.copy(alpha = ACTION_SCRIM_ALPHA),
                    startY = from,
                    endY = size.height,
                ),
                topLeft = Offset(0f, from),
                size = Size(size.width, size.height - from),
            )
        }
        Box(
            Modifier.fillMaxSize().padding(s.dp(Tokens.Space.s4)),
            contentAlignment = Alignment.BottomStart,
        ) {
            CText(
                stringResource(if (focused) card.focusedText else card.title),
                Tokens.Type.sm,
                Tokens.Palette.text,
                maxLines = ACTION_LINES,
            )
        }
    }
}

private const val ACTION_SCRIM_START = 0.3f
private const val ACTION_SCRIM_ALPHA = 0.92f
private const val ACTION_LINES = 3
