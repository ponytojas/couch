package dev.ponytojas.couch.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import dev.ponytojas.couch.core.GridGeometry
import dev.ponytojas.couch.core.GridScroll
import dev.ponytojas.couch.core.IdleMode
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.Backdrop
import dev.ponytojas.couch.img.ImageLoader
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import dev.ponytojas.couch.tmdb.Tmdb
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFETCH_DELAY_MS = 1_500L
private const val ROTATION_POLL_MS = 500L
private const val IDLE_POLL_MS = 1_000L
private const val QUIET_POLL_MS = 2_000L

/** About 15 steps a second for the idle drift (see HomeScreen). */
private const val DRIFT_STEP_MS = 66L
private const val CANVAS_RATIO = 9f / 16f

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
        val spec = state.hero
        // A moment after the focus rests, look the item up on TMDB (cache first, then network).
        // The lookup starts at once (the row is prefetched, so mostly it is a cache hit); if it
        // takes longer than motion.duration.normal the item's own art shows and TMDB's follows.
        LaunchedEffect(state.heroItem?.id, state.tmdbState) {
            val item = state.heroItem
            if (item != null) {
                launch { state.ensureEnriched(item) }
                delay(Tokens.Motion.normal.toLong())
                state.stopWaiting(item)
            }
        }
        LaunchedEffect(state.rowKey, state.tmdbState) {
            delay(PREFETCH_DELAY_MS)
            state.prefetchRow()
        }
        // Rest-hero rotation: the timer runs only while focus rests on a rotating dock app and
        // couch is on top; the polling loop does not exist otherwise.
        LaunchedEffect(state.rotationScope, state.resumed, state.rotationSeconds) {
            state.syncRotation()
            if (state.rotationScope == null || !state.resumed) return@LaunchedEffect
            while (true) {
                delay(ROTATION_POLL_MS)
                state.rotationTick()
            }
        }
        // Idle mode: a once-a-second clock, only while the setting is on.
        LaunchedEffect(state.idleMinutes > 0) {
            if (state.idleMinutes == 0) return@LaunchedEffect
            while (true) {
                state.idleTick()
                delay(IDLE_POLL_MS)
            }
        }
        // A console card leaves after its time to live.
        val deadline = state.consoleDeadline
        LaunchedEffect(deadline) {
            if (deadline == null) return@LaunchedEffect
            delay(maxOf(deadline - SystemClock.elapsedRealtime(), 0L))
            state.expireConsoles()
        }
        val neighbours = state.neighbourArt
        LaunchedEffect(neighbours) {
            delay(Tokens.Motion.normal.toLong())
            neighbours.forEach { ImageLoader.prefetchHero(it) }
        }
        // Today's pictures go to disk while nobody is using the remote, one by one: the first walk
        // through the row then decodes small files instead of downloading.
        val upcoming = state.upcomingArt
        LaunchedEffect(upcoming, state.resumed) {
            if (!state.resumed) return@LaunchedEffect
            for (path in upcoming) {
                while (!state.quiet()) delay(QUIET_POLL_MS)
                ImageLoader.prefetchHero(ImageSrc.Uri(Tmdb.backdropUrl(path)))
                ImageLoader.prefetch(
                    ImageSrc.Uri(Tmdb.cardUrl(path)),
                    s.pxInt(Metrics.cardW),
                    s.pxInt(Metrics.cardH),
                )
            }
        }
        val hero = rememberHero(spec.art, spec.banner, spec.keepArt)
        val reveal by
            animateFloatAsState(
                if (state.revealed) 1f else 0f,
                tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                label = "reveal",
            )
        val step = s.px(Metrics.dockStep)
        // A panel or sheet is alone on the art: nothing legible is left behind it.
        val covered = state.screen != Screen.HOME || state.detail != null
        // Idle mode: the chrome fades out as one layer (alpha only) and the art drifts slowly; both
        // are read in the layer lambdas, so nothing recomposes per frame. Low-resolution art
        // (a kept picture, a banner) stays still.
        val chrome by
            animateFloatAsState(
                if (state.idle || covered) 0f else 1f,
                tween(
                    if (state.idle) Tokens.Motion.expressive else Tokens.Motion.normal,
                    easing = Tokens.Motion.standardEasing,
                ),
                label = "chrome",
            )
        val drift = remember { Animatable(0f) }
        val drifting = state.idle && !spec.keepArt && (spec.art != null || spec.waiting)
        LaunchedEffect(drifting) {
            if (drifting) {
                // The drift moves a fraction of a pixel per frame: stepping it a few times a second
                // looks the same as every vsync and lets the screen sit still in between (at full
                // rate it kept a core and SurfaceFlinger busy for as long as idle lasted).
                val leg = Tokens.Motion.ambient.toFloat()
                val start = SystemClock.uptimeMillis()
                while (true) {
                    val t = ((SystemClock.uptimeMillis() - start) % (2 * leg.toLong())) / leg
                    drift.snapTo(EaseInOutSine.transform(if (t <= 1f) t else 2f - t))
                    delay(DRIFT_STEP_MS)
                }
            } else {
                drift.animateTo(
                    0f,
                    tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                )
            }
        }

        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val d = drift.value
                    scaleX = 1f + IdleMode.ZOOM * d
                    scaleY = scaleX
                    translationX = -size.width * IdleMode.PAN_X * d
                    translationY = size.height * IdleMode.PAN_Y * d
                }
            ) {
                Background(hero) { topAlpha }
            }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = chrome }) {

                // The dock panel is its own layer that only translates with the grid scroll, so its
                // display list is not redrawn while the grid scrolls (the glass moves with its
                // row).
                // The rounded clip is the layer's own (a fast analytic one), not a path clip.
                Box(
                    Modifier.offset { IntOffset(s.px(Tokens.Layout.dockInsetX).roundToInt(), 0) }
                        .offset { IntOffset(0, s.px(Tokens.Layout.dockTop).roundToInt()) }
                        .size(s.dp(Metrics.dockW), s.dp(Metrics.dockH))
                        .graphicsLayer {
                            translationY = -scroll.value + reveal * step
                            // Scrolled away from the first row the panel settles back (alpha only,
                            // so
                            // its display list is not redrawn).
                            alpha = lerp(DOCK_SCROLLED_ALPHA, 1f, topAlpha)
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            shape = dockShape
                            clip = true
                        }
                        .drawBehind { drawDock(s, hero) }
                )
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        translationY = -scroll.value + reveal * step
                    }
                ) {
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
                    Shelf(state, spec) { reveal }
                }
                Pill(state, hero)
            }
            if (state.screen == Screen.SETTINGS) SettingsPanel(state)
            // Its sheet replaces it: never two overlays on top of each other.
            if (state.screen == Screen.BROWSE && state.detail == null) BrowsePanel(state)
            state.detail?.let { DetailSheet(state, it) }
        }
    }
}

// ---- full-bleed art ---------------------------------------------------------------------------

/**
 * One art source ready to draw: [full] sharp (the lifted blur for banners), plus the blurred
 * [glass] (shows through the dock and the clock) and [dark] (the scrolled grid) copies.
 */
internal class Art(
    val key: String,
    val full: ImageBitmap,
    val glass: ImageBitmap,
    val dark: ImageBitmap,
)

/** Current and previous art with the crossfade between them: at most two are alive. */
@Stable
internal class Hero(initial: Art?) {
    var current by mutableStateOf(initial)
    var previous by mutableStateOf<Art?>(null)
    val mix = Animatable(1f)

    suspend fun show(next: Art?) {
        // Nothing to show (the Settings tile): the last art stays.
        if (next == null || next.key == current?.key) return
        previous = current
        current = next
        try {
            mix.snapTo(0f)
            mix.animateTo(
                1f,
                tween(Tokens.Motion.expressive, easing = Tokens.Motion.expressiveEasing),
            )
        } finally {
            // Interrupted (focus moved on and the next art keeps the picture): never leave the two
            // pictures half-mixed on screen, the new one is simply shown.
            withContext(NonCancellable) { mix.snapTo(1f) }
            previous = null
        }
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
private fun rememberHero(primary: ImageSrc?, fallback: ImageSrc?, keep: Boolean): Hero {
    val hero = remember { Hero(peekArt(primary) ?: peekArt(fallback)) }
    LaunchedEffect(primary, fallback, keep) {
        // [keep]: the picture on screen stays; the banner is only the art when there is none yet.
        if (keep && hero.current != null) return@LaunchedEffect
        hero.show(loadArt(primary) ?: loadArt(fallback))
    }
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
internal fun DrawScope.drawGlassBacking(art: Art?, s: Scale, x: Float, y: Float) {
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
            val id = (tile as Tile.App).app.pkg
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
    val src = (tile as Tile.App).app.banner
    val bmp =
        rememberImage(
            src,
            s.pxInt(w * Tokens.Motion.focusScale),
            s.pxInt(h * Tokens.Motion.focusScale),
            // Only the dock row's banners can become the full-bleed art.
            backdrop = !named,
        )
    // Dark icons get the light rim on focus so their edge reads; light ones do not need it.
    val dark = (Backdrop.luminance(src) ?: 0f) < DARK_ICON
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
    }
    // Only rows 2 and below name the focused icon; the first row is named by the shelf title.
    if (focused && named) {
        val label = (tile as Tile.App).app.label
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
