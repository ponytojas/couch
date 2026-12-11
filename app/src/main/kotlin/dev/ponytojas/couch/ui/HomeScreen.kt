package dev.ponytojas.couch.ui

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import java.util.Date
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L

@Composable
fun HomeScreen(state: HomeState) {
    ProvideScale {
        val s = LocalScale.current
        Box(Modifier.fillMaxSize().background(Tokens.Palette.bg)) {
            val scroll = remember { Animatable(0f) }
            val row = state.focus.index / Tokens.Layout.columns
            val stride = rowStride(s)
            val gridTop = s.px(Tokens.Layout.shelfHeight)
            val keyline = s.px(Tokens.Layout.safeY + Tokens.Layout.tileApp.h + Tokens.Space.s20)
            val target = if (row == 0) 0f else gridTop + row * stride - keyline
            LaunchedEffect(target) {
                scroll.animateTo(
                    target,
                    tween(Tokens.Motion.normal, easing = Tokens.Motion.standardEasing),
                )
            }

            Box(Modifier.fillMaxSize().graphicsLayer { translationY = -scroll.value }) {
                Box(Modifier.fillMaxWidth().height(s.dp(Tokens.Layout.shelfHeight))) {
                    Shelf(state)
                }
                Grid(state, row)
            }

            // Top scrim only once the grid has scrolled, so the shelf heading stays untouched.
            val fade = s.px(Tokens.Space.s20)
            Box(
                Modifier.fillMaxWidth()
                    .height(s.dp(Tokens.Layout.safeY + Tokens.Space.s20))
                    .graphicsLayer { alpha = (scroll.value / fade).coerceIn(0f, 1f) }
                    .background(
                        Brush.verticalGradient(listOf(Tokens.Palette.bg, Color.Transparent))
                    )
            )
            Clock()
            if (state.editing) EditHint()
            if (state.screen == Screen.SETTINGS) SettingsPanel(state)
        }
    }
}

private fun rowStride(s: Scale) =
    s.px(Tokens.Layout.tileApp.h + Tokens.Space.s12 + Tokens.Layout.rowGap)

@Composable
private fun Grid(state: HomeState, focusRow: Int) {
    val s = LocalScale.current
    val cols = Tokens.Layout.columns
    val first = maxOf(focusRow - 1, 0)
    val last = focusRow + 2
    val tiles = state.tiles
    tiles.forEachIndexed { i, tile ->
        val r = i / cols
        if (r in first..last) {
            val id = (tile as? Tile.App)?.app?.pkg ?: "settings"
            key(id) {
                GridTile(
                    tile = tile,
                    x =
                        s.px(
                            Tokens.Layout.safeX +
                                (i % cols) * (Tokens.Layout.tileApp.w + Tokens.Layout.tileGap)
                        ),
                    y = s.px(Tokens.Layout.shelfHeight) + r * rowStride(s),
                    focused = state.focus.zone == Zone.GRID && state.focus.index == i,
                    editing = state.editing,
                )
            }
        }
    }
}

@Composable
private fun GridTile(tile: Tile, x: Float, y: Float, focused: Boolean, editing: Boolean) {
    val s = LocalScale.current
    val w = Tokens.Layout.tileApp.w
    val h = Tokens.Layout.tileApp.h
    val p = focusProgress(focused)
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.md))
    val rest = if (editing) Tokens.Layout.restDim * Tokens.Layout.restDim else Tokens.Layout.restDim
    Box(
        Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(s.dp(w), s.dp(h))
            .lift(p, s, shape, rest)
            .background(Tokens.Palette.surface)
    ) {
        when (tile) {
            is Tile.App -> {
                val bmp =
                    rememberImage(
                        ImageSrc.App(tile.app.component),
                        s.pxInt(w * Tokens.Motion.focusScale),
                        s.pxInt(h * Tokens.Motion.focusScale),
                    )
                if (bmp != null) {
                    Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
            Tile.Settings ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CText(
                        "Settings",
                        Tokens.Type.md,
                        Tokens.Palette.text,
                        weight = Tokens.Type.weight_medium,
                    )
                }
        }
    }
    if (focused) {
        val label =
            when (tile) {
                is Tile.App -> tile.app.label
                Tile.Settings -> "Settings"
            }
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            a.animateTo(1f, tween(Tokens.Motion.fast, easing = Tokens.Motion.standardEasing))
        }
        Box(
            Modifier.offset {
                    IntOffset(x.roundToInt(), (y + s.px(h + Tokens.Space.s4)).roundToInt())
                }
                .width(s.dp(w))
                .graphicsLayer { alpha = a.value },
            contentAlignment = Alignment.TopCenter,
        ) {
            CText(label, Tokens.Type.sm, Tokens.Palette.text, align = TextAlign.Center)
        }
    }
}

@Composable
private fun Clock() {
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
        Modifier.fillMaxSize()
            .padding(end = s.dp(Tokens.Layout.safeX), top = s.dp(Tokens.Layout.safeY)),
        contentAlignment = Alignment.TopEnd,
    ) {
        CText(now, Tokens.Type.lg, Tokens.Palette.textMuted)
    }
}

@Composable
private fun EditHint() {
    val s = LocalScale.current
    Box(
        Modifier.fillMaxSize().padding(bottom = s.dp(Tokens.Layout.safeY)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier.background(
                    Tokens.Palette.surfaceRaised,
                    RoundedCornerShape(s.dp(Tokens.Radius.xl)),
                )
                .padding(horizontal = s.dp(Tokens.Space.s8), vertical = s.dp(Tokens.Space.s4))
        ) {
            CText(
                "Move with the arrows   OK saves   Back cancels   Menu hides",
                Tokens.Type.sm,
                Tokens.Palette.text,
            )
        }
    }
}
