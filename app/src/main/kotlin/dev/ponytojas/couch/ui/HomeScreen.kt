package dev.ponytojas.couch.ui

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as colorLerp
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
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import java.util.Date
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L
private const val CANVAS_RATIO = 9f / 16f
private const val REST_LUMA_CAP = 0.4f
private const val FADE_START = 0.35f
private const val FOCUS_VEIL = 0.12f
private const val GEAR_SIZE = 0.4f
private const val GEAR_RING = 0.62f
private const val GEAR_HUB = 0.22f
private const val GEAR_TEETH = 8
private const val GEAR_TOOTH = 0.3f
private val LEFT_CENTER = TransformOrigin(0f, 0.5f)

private fun geometry() =
    GridGeometry(
        gridTop = Tokens.Layout.shelfHeight,
        tileH = Metrics.appH,
        rowGap = Tokens.Layout.rowGap,
        safeTop = Tokens.Layout.safeY,
        safeBottom = Tokens.Layout.maxWidth * CANVAS_RATIO - Tokens.Layout.safeY,
        overhang = Metrics.appOverhang,
        labelSlot = Metrics.appLabelSlot,
    )

@Composable
fun HomeScreen(state: HomeState) {
    ProvideScale {
        val s = LocalScale.current
        Box(Modifier.fillMaxSize()) {
            BackdropLayer(backdropSource(state))

            val g = remember { geometry() }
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
            // The shelf and the clock leave while the grid is scrolled (they would collide with
            // it).
            val atTop = targetCanvas == 0f
            val topAlpha by
                animateFloatAsState(
                    if (atTop) 1f else 0f,
                    tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                    label = "top",
                )

            // The band is drawn behind the scrolling content (not as a sized child, which the
            // screen constraints would cut off), so it keeps covering the screen while scrolled.
            val feather = Tokens.Space.s12
            val bandH = rowCount * g.pitch + Tokens.Layout.maxWidth
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { translationY = -scroll.value }
                    .drawBehind {
                        // Glass band bleeding to the screen edges: feathered top, no bottom edge,
                        // one gradient rect and no layer.
                        val top = s.px(g.gridTop - feather)
                        val clear = Tokens.Palette.glass.copy(alpha = 0f)
                        drawRect(
                            Brush.verticalGradient(
                                0f to clear,
                                feather / bandH to Tokens.Palette.glass,
                                1f to Tokens.Palette.glass,
                                startY = top,
                                endY = top + s.px(bandH),
                            ),
                            topLeft = Offset(0f, top),
                            size = Size(size.width, s.px(bandH)),
                        )
                    }
            ) {
                Box(
                    Modifier.fillMaxWidth().height(s.dp(Tokens.Layout.shelfHeight)).graphicsLayer {
                        alpha = topAlpha
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                ) {
                    Shelf(state)
                }
                Grid(state, shownRows, g) { top ->
                    GridScroll.edgeAlpha(top - scroll.value / unit, g)
                }
            }

            Clock(
                Modifier.graphicsLayer {
                    alpha = topAlpha
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            )
            if (state.screen == Screen.SETTINGS) SettingsPanel(state)
        }
    }
}

/** Art behind everything: the first Continue Watching card of the shelf app, else its banner. */
private fun backdropSource(state: HomeState): ImageSrc? {
    val tile = state.shelfTile
    val card = state.cardsFor(tile).firstOrNull() as? ShelfCard.Content
    card?.item?.artUri?.let {
        return ImageSrc.Uri(it)
    }
    return (tile as? Tile.App)?.app?.component?.let { ImageSrc.App(it) }
}

/**
 * Draws the previous and the current backdrop with paint alpha (no offscreen layer, which would
 * cost a full-screen GPU buffer). The scrim is baked into the bitmaps.
 */
@Composable
private fun BackdropLayer(src: ImageSrc?) {
    var current by remember {
        mutableStateOf<ImageBitmap?>(src?.let { Backdrop.peek(it)?.asImageBitmap() })
    }
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    val mix = remember { Animatable(1f) }
    LaunchedEffect(src) {
        val next = src?.let { Backdrop.get(it)?.asImageBitmap() }
        if (next === current) return@LaunchedEffect
        previous = current
        current = next
        mix.snapTo(0f)
        mix.animateTo(
            1f,
            tween(Tokens.Motion.expressive, easing = Tokens.Motion.expressiveEasing),
        )
        previous = null
    }
    Canvas(Modifier.fillMaxSize()) {
        val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (current == null) drawRect(Tokens.Palette.bg)
        previous?.let { drawImage(it, dstSize = dst) }
        current?.let { drawImage(it, dstSize = dst, alpha = mix.value) }
        // One long soft fade into the page background at the shelf boundary (no stripe, no layer).
        val shelfEnd = size.width * Tokens.Layout.shelfHeight / Tokens.Layout.maxWidth
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                FADE_START to Color.Transparent,
                1f to Tokens.Palette.bg,
                startY = 0f,
                endY = shelfEnd,
            ),
            size = Size(size.width, shelfEnd),
        )
        drawRect(
            Tokens.Palette.bg,
            topLeft = Offset(0f, shelfEnd),
            size = Size(size.width, size.height - shelfEnd),
        )
    }
}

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
                            Tokens.Layout.safeX +
                                (i % cols) * (Metrics.appW + Tokens.Layout.tileGap)
                        ),
                    y = s.px(rowTop),
                    focused = state.focus.zone == Zone.GRID && state.focus.index == i,
                    editing = state.editing,
                    firstColumn = i % cols == 0,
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
    editing: Boolean,
    firstColumn: Boolean,
    fade: () -> Float,
) {
    val s = LocalScale.current
    val w = Metrics.appW
    val h = Metrics.appH
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.md))
    val src = (tile as? Tile.App)?.app?.component?.let { ImageSrc.App(it) }
    val bmp = src?.let {
        rememberImage(
            it,
            s.pxInt(w * Tokens.Motion.focusScale),
            s.pxInt(h * Tokens.Motion.focusScale),
        )
    }
    // Luminance-aware rest brightness: bright banners are dimmed more, so none outshines the
    // focused tile. The tile body itself stays opaque; only the banner art is dimmed.
    val luma = src?.let { Backdrop.luminance(it) }
    val dim = restBrightness(luma)
    // Dark banners also get lighter when focused (a neutral veil), so their lift reads as
    // luminance and not only as a shadow on a dark band.
    val veil = focusVeil(luma)
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(
                p,
                s,
                shape,
                // Edit mode: every tile but the moving one sits further back.
                rest = if (editing) Tokens.Layout.restDim else 1f,
                origin = if (firstColumn) LEFT_CENTER else TransformOrigin.Center,
                fade = fade,
            )
    ) {
        // Body: opaque raised surface at rest, one neutral step brighter on focus (so a dark
        // tile's lift also reads as luminance), then the banner on top.
        Canvas(Modifier.fillMaxSize()) {
            drawRect(colorLerp(Tokens.Palette.surfaceRaised, Tokens.Palette.borderStrong, p.value))
            bmp?.let {
                drawImage(
                    it,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                )
            }
            // Rest dim multiplies towards black (never towards the dark background, which would
            // turn light banners flat grey).
            if (p.value < 1f) drawRect(Tokens.Palette.bg, alpha = 1f - lerp(dim, 1f, p.value))
            if (bmp != null && veil > 0f && p.value > 0f) {
                drawRect(Tokens.Palette.text, alpha = veil * p.value)
            }
        }
        if (tile == Tile.Settings) Gear()
    }
    if (focused) {
        val label =
            when (tile) {
                is Tile.App -> tile.app.label
                Tile.Settings -> stringResource(R.string.settings_label)
            }
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            a.animateTo(1f, tween(Tokens.Motion.fast, easing = Tokens.Motion.standardEasing))
        }
        // The first column scales from its left edge: centre the label on the lifted bounds.
        val labelW = if (firstColumn) w * Tokens.Motion.focusScale else w
        Box(
            Modifier.offset {
                    IntOffset(
                        x.roundToInt(),
                        (y + s.px(h + Metrics.appOverhang + Tokens.Space.s3)).roundToInt(),
                    )
                }
                .width(s.dp(labelW))
                .graphicsLayer { alpha = a.value * fade() },
            contentAlignment = Alignment.TopCenter,
        ) {
            CText(label, Tokens.Type.sm, Tokens.Palette.text, align = TextAlign.Center)
        }
    }
}

/** Strength 0..[FOCUS_VEIL] of the focus veil: full for black banners, none at the rest cap. */
private fun focusVeil(luma: Float?): Float {
    val cap = REST_LUMA_CAP * Tokens.Layout.restDim
    if (luma == null || luma >= cap) return 0f
    return (cap - luma) / cap * FOCUS_VEIL
}

/**
 * Rest brightness (multiplier towards black) of a banner with mean luminance [luma]: at most
 * restDim, and low enough that the displayed luminance does not exceed [REST_LUMA_CAP] x restDim
 * (bright banners are dimmed more, so none outshines the focused tile).
 */
private fun restBrightness(luma: Float?): Float {
    val rest = Tokens.Layout.restDim
    if (luma == null || luma <= 0f) return rest
    return (rest * REST_LUMA_CAP / luma).coerceIn(rest * rest * rest, rest)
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

@Composable
private fun Clock(modifier: Modifier) {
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
    Box(
        modifier
            .fillMaxSize()
            .padding(end = s.dp(Tokens.Layout.safeX), top = s.dp(Tokens.Layout.safeY)),
        contentAlignment = Alignment.TopEnd,
    ) {
        CText(now, Tokens.Type.lg, Tokens.Palette.textMuted)
    }
}
