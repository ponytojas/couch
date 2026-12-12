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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.InputKind
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageLoader
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val SCRIM_START = 0.7f
/** Cards across the width from the keyline (the next one peeks in at the edge). */
private const val VISIBLE_CARDS = 4
private const val KEEP_LEFT = 2
private const val STAGGER_FRAMES = 3

/** Width of the title block (canvas px): clear of the clock pill, two lines of the title. */
private const val TITLE_WIDTH = 1100f
private const val TITLE_LINES = 2

/**
 * What heads the screen: the hero (logo or title, metadata, progress), or the edit-mode header. The
 * full-bleed art behind it is drawn by the home screen.
 */
@Composable
fun Shelf(state: HomeState, spec: HeroSpec, reveal: () -> Float) {
    val safe = stringResource(R.string.safe_mode_title)
    val safeSub = stringResource(R.string.safe_mode_sub)
    val s = LocalScale.current
    // The heading follows the hero; the edit header and the safe-mode title replace it.
    val head =
        when {
            state.editing -> null
            state.safeMode -> HeroSpec(safe, safeSub)
            else -> spec
        }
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
            LaunchedEffect(head, state.editing) {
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
                if (state.editing) EditHeader()
                else if (head != null && !head.waiting) TitleBlock(head)
            }
        }
        if (!state.editing) Row(state, reveal)
        if (!state.editing) RotationDots(state)
    }
}

/**
 * Page dots of the rotating hero, bottom-centre just above the dock (where tvOS puts its carousel
 * mark, refs 01 and 08): the metadata block stays clean and the dots sit in the quiet strip of the
 * picture the dock's bottom fade already darkens.
 */
@Composable
private fun RotationDots(state: HomeState) {
    val (count, index) = state.rotationDots ?: return
    val s = LocalScale.current
    val d = Tokens.Space.s2
    val gap = Tokens.Space.s2
    Box(
        Modifier.fillMaxWidth().offset {
            IntOffset(0, s.px(Tokens.Layout.dockTop - Tokens.Space.s8).roundToInt())
        },
        contentAlignment = Alignment.TopCenter,
    ) {
        val on = Tokens.Palette.text
        val off = Tokens.Palette.text.copy(alpha = DOT_OFF_ALPHA)
        androidx.compose.foundation.Canvas(
            Modifier.size(s.dp(count * d + (count - 1) * gap), s.dp(d))
        ) {
            for (i in 0 until count) {
                drawCircle(
                    if (i == index) on else off,
                    radius = s.px(d) / 2f,
                    center = Offset(s.px(i * (d + gap) + d / 2f), size.height / 2f),
                )
            }
        }
    }
}

private const val DOT_OFF_ALPHA = 0.4f

/**
 * The hero's heading: the title logo (aspect kept, left-aligned in its box) or, without one, the
 * name in 2xl bold; one metadata line (sm); for something being watched, "T5 E2 · 56 %" and a thin
 * progress bar. No box: the art's pre-painted shade carries it.
 */
@Composable
private fun TitleBlock(h: HeroSpec) {
    val s = LocalScale.current
    val logo = rememberLogo(h.logo)
    Column {
        if (logo.bmp != null) {
            Logo(logo.bmp)
        } else if (!logo.failed) {
            // Still loading: keep the logo's room so the lines below do not jump when it lands.
            Spacer(Modifier.height(s.dp(Tokens.Layout.heroLogo.h)))
        } else {
            h.title?.let {
                CText(
                    it,
                    Tokens.Type.x2xl,
                    Tokens.Palette.text,
                    weight = Tokens.Type.weight_bold,
                    maxLines = TITLE_LINES,
                    display = true,
                )
            }
        }
        h.meta?.let {
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText(it, Tokens.Type.sm, Tokens.Palette.text)
        }
        h.line?.let {
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText(it, Tokens.Type.sm, Tokens.Palette.text)
        }
        h.progress?.let {
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            ProgressBar(it)
        }
    }
}

internal class LogoState(val bmp: ImageBitmap?, val failed: Boolean)

/** The logo once loaded; the name shows when there is none or it failed, nothing while loading. */
@Composable
internal fun rememberLogo(src: ImageSrc.Uri?): LogoState {
    val s = LocalScale.current
    val w = s.pxInt(Tokens.Layout.heroLogo.w)
    val h = s.pxInt(Tokens.Layout.heroLogo.h)
    if (src == null) return LogoState(null, true)
    var state by
        remember(src) {
            mutableStateOf(LogoState(ImageLoader.peek(src, w, h)?.asImageBitmap(), false))
        }
    LaunchedEffect(src) {
        if (state.bmp == null) {
            val bmp = ImageLoader.load(src, w, h)?.asImageBitmap()
            state = LogoState(bmp, bmp == null)
        }
    }
    return state
}

/** Fits the logo into the `layout.heroLogo` box, left-aligned, aspect kept. */
@Composable
internal fun Logo(bmp: ImageBitmap) {
    val s = LocalScale.current
    val box = Tokens.Layout.heroLogo
    val boxW = s.px(box.w)
    val boxH = s.px(box.h)
    val k = minOf(boxW / bmp.width, boxH / bmp.height)
    Canvas(Modifier.size(s.dp(box.w), s.dp(box.h))) {
        // Bottom-aligned: short and tall logos share the baseline above the metadata.
        val w = (bmp.width * k).roundToInt()
        val h = (bmp.height * k).roundToInt()
        drawImage(
            bmp,
            dstOffset = IntOffset(0, size.height.roundToInt() - h),
            dstSize = IntSize(w, h),
        )
    }
}

/** A thin track with the accent fill: the one place the accent marks progress on the hero. */
@Composable
private fun ProgressBar(progress: Float) {
    val s = LocalScale.current
    Canvas(Modifier.size(s.dp(Tokens.Layout.tileApp.w), s.dp(Tokens.Layout.progressHeight))) {
        val round = CornerRadius(size.height / 2f)
        drawRoundRect(Tokens.Palette.border, size = size, cornerRadius = round)
        drawRoundRect(
            Tokens.Palette.accent,
            size = Size(size.width * progress, size.height),
            cornerRadius = round,
        )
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

/**
 * The content row: composed only while it is out (or sliding), rising with the dock's step and
 * fading in (transform and alpha only).
 */
@Composable
private fun Row(state: HomeState, reveal: () -> Float) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(state.revealed) {
        if (state.revealed) shown = true
        else {
            delay(Tokens.Motion.normal.toLong())
            shown = false
        }
    }
    if (!shown) return
    val s = LocalScale.current
    val step = s.px(Metrics.dockStep)
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            val r = reveal()
            translationY = (1f - r) * step
            alpha = r
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    ) {
        Cards(state, state.shelfCards)
    }
}

@Composable
private fun Cards(state: HomeState, cards: List<ShelfCard>) {
    val s = LocalScale.current
    val left = s.px(Metrics.gridLeft)
    val top = s.px(Metrics.cardTop)
    val stride = s.px(Metrics.cardW + Tokens.Layout.tileGap)
    val idx = state.focus.shelfIndex
    val art = state.dockApp?.component?.let { ImageSrc.App(it) }
    val first = maxOf(idx - KEEP_LEFT, 0)
    val target = first * stride
    val scrollX = remember { Animatable(target) }
    // The cards appear one frame-burst apart instead of all in the frame the row appears, so a
    // key press never composes and decodes five cards at once.
    var composed by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (composed < VISIBLE_CARDS + 1) {
            repeat(STAGGER_FRAMES) { withFrameNanos {} }
            composed++
        }
    }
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
                        is ShelfCard.Content -> "wn${card.item.id}"
                        is ShelfCard.Recommended -> "rec${card.rec.e.type}${card.rec.e.id}"
                        is ShelfCard.Action -> card.action.name
                        is ShelfCard.Console -> "console${card.input.id}"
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
            is ShelfCard.Recommended -> RecommendedCard(card, w, h)
            is ShelfCard.Action -> ActionCard(card, art, w, h, focused)
            is ShelfCard.Console -> ConsoleCardView(card)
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

/** A trending title: its text-free backdrop (w780), nothing else; the hero names it. */
@Composable
private fun RecommendedCard(card: ShelfCard.Recommended, w: Float, h: Float) {
    val s = LocalScale.current
    val src = card.rec.e.backdrop?.let { ImageSrc.Uri(dev.ponytojas.couch.tmdb.Tmdb.cardUrl(it)) }
    val art = rememberImage(src, s.pxInt(w), s.pxInt(h))
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Tokens.Palette.surfaceRaised)
        art?.let {
            drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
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

/**
 * A device that just turned on: the HDMI plug and its name ("PlayStation 4", or the user's own),
 * "Encendida" under it. Plain glass-dark card like the others; OK switches the TV to the input.
 */
@Composable
private fun ConsoleCardView(card: ShelfCard.Console) {
    val s = LocalScale.current
    Box(
        Modifier.fillMaxSize()
            .background(Tokens.Palette.surfaceRaised)
            .padding(s.dp(Tokens.Space.s6))
    ) {
        InputIcon(InputKind.HDMI, Tokens.Palette.text, Tokens.Space.s12)
        Column(Modifier.align(Alignment.BottomStart)) {
            CText(
                card.input.display,
                Tokens.Type.lg,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s1)))
            CText(
                stringResource(R.string.console_on),
                Tokens.Type.sm,
                Tokens.Palette.textMuted,
            )
        }
    }
}
