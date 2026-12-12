package dev.ponytojas.couch.ui

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.GridGeometry
import dev.ponytojas.couch.core.GridScroll
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.Backdrop
import dev.ponytojas.couch.img.ImageLoader
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import java.util.Date
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L
private const val CANVAS_RATIO = 9f / 16f
private const val GEAR_SIZE = 0.4f
private const val GEAR_RING = 0.62f
private const val GEAR_HUB = 0.22f
private const val GEAR_TEETH = 8
private const val GEAR_TOOTH = 0.3f

/** Icons darker than this (mean luminance 0..1) get the light rim on focus. */
private const val DARK_ICON = 0.35f

private fun geometry() =
    GridGeometry(
        gridTop = Metrics.gridTop,
        tileH = Metrics.appH,
        // Space.20 (not layout.rowGap 72): puts the row-2 peek at y 1052 as in the reference.
        rowGap = Tokens.Space.s20,
        safeTop = Tokens.Layout.safeY,
        safeBottom = Tokens.Layout.maxWidth * CANVAS_RATIO - Tokens.Layout.safeY,
        screenBottom = Tokens.Layout.maxWidth * CANVAS_RATIO,
        overhang = Metrics.appOverhang,
        labelSlot = Metrics.appLabelSlot,
    )

@Composable
fun HomeScreen(state: HomeState) {
    ProvideScale {
        val s = LocalScale.current
        val g = remember { geometry() }
        val dockShape = RoundedCornerShape(s.dp(Tokens.Radius.xl))
        val cols = Tokens.Layout.columns
        val rowCount = (state.tiles.size + cols - 1) / cols
        val row = state.focus.index / cols
        val unit = s.px(1f)
        val targetCanvas = GridScroll.scroll(row, rowCount, g)
        val scroll = remember { Animatable(targetCanvas * unit) }
        var shownRows by remember {
            mutableStateOf(GridScroll.visibleRows(targetCanvas, rowCount, g))
        }
        LaunchedEffect(targetCanvas, rowCount, row) {
            val next = GridScroll.visibleRows(targetCanvas, rowCount, g)
            shownRows =
                minOf(shownRows.first, next.first, row)..maxOf(shownRows.last, next.last, row)
            scroll.animateTo(
                targetCanvas * unit,
                tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
            )
            shownRows = next
        }
        // 1 while the focus is in the first row or the cards, 0 once the grid has scrolled: the
        // art then crossfades to its blurred, darkened copy and title and cards leave.
        val topAlpha by
            animateFloatAsState(
                if (targetCanvas == 0f) 1f else 0f,
                tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                label = "top",
            )
        val item = state.heroItem
        val hero =
            rememberHero(
                primary = item?.artUri?.let { ImageSrc.Uri(it) },
                fallback = (state.shelfTile as? Tile.App)?.app?.component?.let { ImageSrc.App(it) },
            )

        Box(Modifier.fillMaxSize()) {
            Background(hero) { topAlpha }

            // The dock panel is its own layer that only translates with the grid scroll, so its
            // display list is not redrawn while the grid scrolls (the glass moves with its row).
            // The rounded clip is the layer's own (a fast analytic one), not a path clip.
            Box(
                Modifier.offset { IntOffset(s.px(Tokens.Layout.dockInsetX).roundToInt(), 0) }
                    .offset { IntOffset(0, s.px(Tokens.Layout.dockTop).roundToInt()) }
                    .size(s.dp(Metrics.dockW), s.dp(Metrics.dockH))
                    .graphicsLayer {
                        translationY = -scroll.value
                        // Scrolled away from the first row the panel settles back (alpha only, so
                        // its display list is not redrawn).
                        alpha = lerp(DOCK_SCROLLED_ALPHA, 1f, topAlpha)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        shape = dockShape
                        clip = true
                    }
                    .drawBehind { drawDock(s, hero) }
            )
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = -scroll.value }) {
                Grid(state, shownRows, g) { top ->
                    GridScroll.edgeAlpha(top - scroll.value / unit, g)
                }
            }

            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = topAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            ) {
                Shelf(state)
            }
            Clock(hero)
            if (state.screen == Screen.SETTINGS) SettingsPanel(state)
        }
    }
}

// ---- full-bleed art ---------------------------------------------------------------------------

/**
 * One art source ready to draw: [full] sharp (the lifted blur for banners), plus the blurred
 * [glass] (shows through the dock and the clock) and [dark] (the scrolled grid) copies.
 */
private class Art(
    val key: String,
    val full: ImageBitmap,
    val glass: ImageBitmap,
    val dark: ImageBitmap,
)

/** Current and previous art with the crossfade between them: at most two are alive. */
@Stable
private class Hero(initial: Art?) {
    var current by mutableStateOf(initial)
    var previous by mutableStateOf<Art?>(null)
    val mix = Animatable(1f)

    suspend fun show(next: Art?) {
        // Nothing to show (the Settings tile): the last art stays.
        if (next == null || next.key == current?.key) return
        previous = current
        current = next
        mix.snapTo(0f)
        mix.animateTo(
            1f,
            tween(Tokens.Motion.expressive, easing = Tokens.Motion.expressiveEasing),
        )
        previous = null
    }
}

private fun artOf(key: String, full: android.graphics.Bitmap, e: Backdrop.Entry?) =
    Art(
        key,
        full.asImageBitmap(),
        (e?.glass ?: full).asImageBitmap(),
        (e?.dark ?: full).asImageBitmap(),
    )

/** An app's banner as art: its lifted, less blurred copy is the picture. */
private fun bannerOf(key: String, e: Backdrop.Entry) =
    Art(key, (e.frost ?: e.dark).asImageBitmap(), e.glass.asImageBitmap(), e.dark.asImageBitmap())

private fun peekArt(src: ImageSrc?): Art? =
    when (src) {
        is ImageSrc.Uri -> ImageLoader.peekHero(src)?.let { artOf(src.key, it, Backdrop.peek(src)) }
        is ImageSrc.App -> Backdrop.peek(src)?.let { bannerOf(src.key, it) }
        null -> null
    }

private suspend fun loadArt(src: ImageSrc?): Art? =
    when (src) {
        is ImageSrc.Uri -> ImageLoader.loadHero(src)?.let { artOf(src.key, it, Backdrop.peek(src)) }
        is ImageSrc.App -> Backdrop.get(src)?.let { bannerOf(src.key, it) }
        null -> null
    }

/** The art for [primary] (a content image), else [fallback] (the app's banner, blurred). */
@Composable
private fun rememberHero(primary: ImageSrc?, fallback: ImageSrc?): Hero {
    val hero = remember { Hero(peekArt(primary) ?: peekArt(fallback)) }
    LaunchedEffect(primary, fallback) { hero.show(loadArt(primary) ?: loadArt(fallback)) }
    return hero
}

/**
 * The art fills the screen: sharp and at full colour. Its legibility gradients (lower part, behind
 * the title) are baked into the pixels ([dev.ponytojas.couch.core.Shade]). Previous and current art
 * crossfade with paint alpha (no offscreen layer); [topAlpha] fades the darkened blurred copy in
 * when the grid scrolls.
 */
@Composable
private fun Background(hero: Hero, topAlpha: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val blurred = 1f - topAlpha()
        // Scrolled away from the first row: only the blurred copy shows (one draw, not three).
        if (blurred >= 1f) {
            hero.current?.let { drawImage(it.dark, dstSize = dst) }
            return@Canvas
        }
        if (hero.previous == null) drawRect(Tokens.Palette.bg)
        hero.previous?.let { drawImage(it.full, dstSize = dst) }
        hero.current?.let { drawImage(it.full, dstSize = dst, alpha = hero.mix.value) }
        if (blurred > 0f) hero.current?.let { drawImage(it.dark, dstSize = dst, alpha = blurred) }
    }
}

/**
 * The dock: one rounded glass slab behind the first row. Glass = a pre-blurred tiny copy of the art
 * (drawn in screen space, so it is in register while the focus is in the first row) under the glass
 * token, so the art glows through, and a hairline rim that is brightest on the top edge. No live
 * blur, no offscreen layer.
 */
private fun DrawScope.drawDock(s: Scale, hero: Hero) {
    val r = s.px(Tokens.Radius.xl)
    val rim = s.px(Tokens.Border.thin)
    drawGlassBacking(
        hero.current,
        s,
        s.px(Tokens.Layout.dockInsetX),
        s.px(Tokens.Layout.dockTop),
    )
    drawRect(Tokens.Palette.glass)
    val edge = Tokens.Palette.glassEdge
    drawRoundRect(
        Brush.verticalGradient(
            0f to edge,
            1f to edge.copy(alpha = edge.alpha * RIM_BOTTOM),
        ),
        topLeft = Offset(rim / 2f, rim / 2f),
        size = Size(size.width - rim, size.height - rim),
        cornerRadius = CornerRadius(r - rim / 2f),
        style = Stroke(rim),
    )
}

/**
 * The blurred copy of the art that shows through glass: the whole-screen bitmap drawn in screen
 * space (the glass element's origin is at [x], [y] on screen), so it is in register with the art
 * around the element; the element's own clip cuts it out.
 */
private fun DrawScope.drawGlassBacking(art: Art?, s: Scale, x: Float, y: Float) {
    art ?: return
    val w = s.px(Tokens.Layout.maxWidth).roundToInt()
    drawImage(
        art.glass,
        dstOffset = IntOffset(-x.roundToInt(), -y.roundToInt()),
        dstSize = IntSize(w, w * 9 / 16),
    )
}

private const val RIM_BOTTOM = 0.25f
private const val DOCK_SCROLLED_ALPHA = 0.5f

// ---- grid -------------------------------------------------------------------------------------

@Composable
private fun Grid(
    state: HomeState,
    rows: IntRange,
    g: GridGeometry,
    edge: (rowTop: Float) -> Float,
) {
    val s = LocalScale.current
    val cols = Tokens.Layout.columns
    state.tiles.forEachIndexed { i, tile ->
        val r = i / cols
        if (r in rows) {
            val id = (tile as? Tile.App)?.app?.pkg ?: "settings"
            val rowTop = g.gridTop + r * g.pitch
            key(id) {
                GridTile(
                    tile = tile,
                    x =
                        s.px(
                            Metrics.gridLeft + (i % cols) * (Metrics.appW + Tokens.Layout.tileGap)
                        ),
                    y = s.px(rowTop),
                    focused = state.focus.zone == Zone.GRID && state.focus.index == i,
                    named = r > 0,
                    moving =
                        state.editing && state.focus.zone == Zone.GRID && state.focus.index == i,
                    fade = { edge(rowTop) },
                )
            }
        }
    }
}

@Composable
private fun GridTile(
    tile: Tile,
    x: Float,
    y: Float,
    focused: Boolean,
    named: Boolean,
    moving: Boolean,
    fade: () -> Float,
) {
    val s = LocalScale.current
    val w = Metrics.appW
    val h = Metrics.appH
    val p = focusProgress(focused)
    // The tile being moved in edit mode wobbles a little, so it never looks like plain focus.
    val wobble = if (moving) wobble() else null
    val radius = s.px(Tokens.Radius.md)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.md))
    val src = (tile as? Tile.App)?.app?.component?.let { ImageSrc.App(it) }
    val bmp = src?.let {
        rememberImage(
            it,
            s.pxInt(w * Tokens.Motion.focusScale),
            s.pxInt(h * Tokens.Motion.focusScale),
        )
    }
    // Dark icons get the light rim on focus so their edge reads; light ones do not need it.
    val dark = (src?.let { Backdrop.luminance(it) } ?: 0f) < DARK_ICON
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(p, s, shape, fade = fade, tilt = { wobble?.value ?: 0f })
    ) {
        // Full colour at rest and in focus: only size, shadow and sheen change.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Tokens.Palette.surfaceRaised)
            bmp?.let {
                drawImage(
                    it,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                )
            }
            drawFocusSheen(p.value)
            if (dark) drawIconRim(p.value, s, radius)
        }
        if (tile == Tile.Settings) Gear()
    }
    // Only rows 2 and below name the focused icon; the first row is named by the shelf title.
    if (focused && named) {
        val label =
            when (tile) {
                is Tile.App -> tile.app.label
                Tile.Settings -> stringResource(R.string.settings_label)
            }
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            a.animateTo(1f, tween(Tokens.Motion.fast, easing = Tokens.Motion.standardEasing))
        }
        Box(
            Modifier.offset {
                    IntOffset(
                        x.roundToInt(),
                        (y + s.px(h + Metrics.appOverhang + Tokens.Space.s3)).roundToInt(),
                    )
                }
                .width(s.dp(w))
                .graphicsLayer { alpha = a.value * fade() },
            contentAlignment = Alignment.TopCenter,
        ) {
            CText(label, Tokens.Type.sm, Tokens.Palette.text, align = TextAlign.Center)
        }
    }
}

/**
 * Rotation (degrees) of the tile being moved: swings between -focusTiltDeg/2 and +focusTiltDeg/2,
 * one way in `motion.duration.expressive`, so a full loop takes twice that.
 */
@Composable
private fun wobble(): State<Float> {
    val half = Tokens.Motion.focusTiltDeg / 2f
    return rememberInfiniteTransition(label = "wobble")
        .animateFloat(
            -half,
            half,
            infiniteRepeatable(
                tween(Tokens.Motion.expressive, easing = Tokens.Motion.standardEasing),
                RepeatMode.Reverse,
            ),
            label = "wobble",
        )
}

/** The Settings tile: one gear glyph, its name only appears in the focus label. */
@Composable
private fun Gear() {
    val s = LocalScale.current
    val color = Tokens.Palette.textMuted
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(s.dp(Metrics.appH * GEAR_SIZE))) {
            val r = size.minDimension / 2f
            val c = center
            drawCircle(color, radius = r * GEAR_RING, style = Stroke(width = r * GEAR_HUB))
            repeat(GEAR_TEETH) { i ->
                rotate(i * (360f / GEAR_TEETH), c) {
                    drawLine(
                        color,
                        Offset(c.x, c.y - r * GEAR_RING),
                        Offset(c.x, c.y - r),
                        strokeWidth = r * GEAR_TOOTH,
                        cap = StrokeCap.Butt,
                    )
                }
            }
        }
    }
}

/**
 * The clock: a glass pill top-right (the art blurred under the glass token, full radius, hairline
 * rim), its right edge on the dock's, its text on the safe keyline.
 */
@Composable
private fun Clock(hero: Hero) {
    val s = LocalScale.current
    val context = LocalContext.current
    var now by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val format = DateFormat.getTimeFormat(context)
        while (true) {
            now = format.format(Date())
            kotlinx.coroutines.delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
        }
    }
    val pill = RoundedCornerShape(s.dp(Tokens.Radius.full))
    var at by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.fillMaxSize()
            .padding(end = s.dp(Tokens.Layout.dockInsetX), top = s.dp(Tokens.Layout.safeY)),
        contentAlignment = Alignment.TopEnd,
    ) {
        Box(
            Modifier.height(s.dp(CLOCK_HEIGHT))
                .onGloballyPositioned { at = it.positionInRoot() }
                .clip(pill)
                .drawBehind {
                    drawGlassBacking(hero.current, s, at.x, at.y)
                    drawRect(Tokens.Palette.glass)
                }
                .border(s.dp(Tokens.Border.thin), Tokens.Palette.glassEdge, pill)
                .padding(horizontal = s.dp(Tokens.Layout.dockPad)),
            contentAlignment = Alignment.Center,
        ) {
            CText(now, Tokens.Type.sm, Tokens.Palette.text, weight = Tokens.Type.weight_medium)
        }
    }
}

/** space.12 + space.3 = 60 px: the reference pill is about 58. */
private val CLOCK_HEIGHT = Tokens.Space.s12 + Tokens.Space.s3
