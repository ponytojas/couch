package dev.ponytojas.couch.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.InputSignal
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.data.Secrets
import dev.ponytojas.couch.gen.Tokens
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Share of the avatar's height the person glyph's head takes. */
private const val HEAD = 0.2f
private const val HEAD_AT = 0.4f
private const val SHOULDERS = 0.34f
private const val SHOULDERS_AT = 0.98f

/** Where in the (portrait) picture the square crop starts, 0 = top: Memoji faces sit high. */
private const val CROP_TOP = 0.2f

/**
 * The glass pill top-right: the time and, at its right end, the user's round avatar. It is the last
 * stop of the focus path (up from the content row); focused it lifts like a tile, OK opens the
 * panel under it. Same glass as the dock: the blurred art under the glass token, hairline rim.
 */
@Composable
internal fun Pill(state: HomeState, hero: Hero) {
    val s = LocalScale.current
    val context = LocalContext.current
    // The system's minute tick (and time, zone or format changes) drives the clock: a timer would
    // not count the time the TV spent in standby and could show a stale time on waking.
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    tick++
                }
            }
        context.registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            },
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    // Read again on every tick and whenever couch comes back on top (12/24 h may have changed).
    val now = remember(tick, state.resumed) { DateFormat.getTimeFormat(context).format(Date()) }
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.full))
    val focused = state.focus.zone == Zone.PILL
    val p = focusProgress(focused)
    val avatar = rememberAvatar()
    var at by remember { mutableStateOf(Offset.Zero) }
    val h = Tokens.Layout.pillHeight
    Box(
        Modifier.fillMaxSize()
            .padding(end = s.dp(Tokens.Layout.dockInsetX), top = s.dp(Tokens.Layout.safeY)),
        contentAlignment = Alignment.TopEnd,
    ) {
        Row(
            Modifier.height(s.dp(h))
                .onGloballyPositioned { at = it.positionInRoot() }
                .lift(p, s, shape, origin = TransformOrigin(1f, 0f))
                .drawBehind {
                    drawGlassBacking(hero.current, s, at.x, at.y)
                    drawRect(Tokens.Palette.glass)
                    drawFocusSheen(p.value)
                }
                .border(s.dp(Tokens.Border.thin), Tokens.Palette.glassEdge, shape)
                .padding(
                    start = s.dp(Tokens.Space.s6),
                    end = s.dp(Tokens.Space.s1 * 2f),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CText(
                now,
                Tokens.Type.sm,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_medium,
                display = true,
            )
            Spacer(Modifier.width(s.dp(Tokens.Space.s3)))
            Avatar(avatar, h - Tokens.Space.s1 * 4f)
        }
        if (state.panelOpen) PillPanel(state, hero)
    }
}

/** The avatar picture (private file), decoded off the main thread; null when there is none. */
@Composable
private fun rememberAvatar(): ImageBitmap? =
    produceState<ImageBitmap?>(null, Secrets.version) {
            value =
                withContext(Dispatchers.IO) {
                    try {
                        val f = Secrets.file(Secrets.AVATAR)
                        if (f.isFile) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
                    } catch (_: Throwable) {
                        null
                    }
                }
        }
        .value

/** The avatar as a circle; without a picture, a neutral person glyph. */
@Composable
private fun Avatar(bmp: ImageBitmap?, size: Float) {
    val s = LocalScale.current
    Canvas(Modifier.size(s.dp(size))) {
        val d = this.size.minDimension
        val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, d, d)) }
        clipPath(circle) {
            if (bmp != null) {
                val side = minOf(bmp.width, bmp.height)
                val top = ((bmp.height - side) * CROP_TOP).roundToInt()
                drawImage(
                    bmp,
                    srcOffset = IntOffset((bmp.width - side) / 2, top),
                    srcSize = IntSize(side, side),
                    dstSize = IntSize(d.roundToInt(), d.roundToInt()),
                )
            } else {
                drawRect(Tokens.Palette.surfaceRaised)
                drawCircle(Tokens.Palette.textMuted, d * HEAD, Offset(d / 2f, d * HEAD_AT))
                drawCircle(
                    Tokens.Palette.textMuted,
                    d * SHOULDERS,
                    Offset(d / 2f, d * SHOULDERS_AT),
                )
            }
        }
    }
}

/**
 * The small glass panel under the pill: the TV's settings first, couch's second, "Mi lista y
 * buscar", then the "Entradas" section with the TV's inputs. Same glass as the pill; the selected
 * entry carries the small accent mark.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PillPanel(state: HomeState, hero: Hero) {
    val s = LocalScale.current
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.lg))
    var at by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        Modifier.padding(
            top = s.dp(Tokens.Layout.pillHeight * Tokens.Motion.focusScale + Tokens.Space.s3)
        )
    ) {
        // Never taller than the space above the first content row; longer lists scroll.
        Column(
            Modifier.width(s.dp(Tokens.Layout.tileCard.w * PANEL_WIDTH))
                .heightIn(max = maxHeight * PANEL_MAX_HEIGHT)
                .onGloballyPositioned { at = it.positionInRoot() }
                .clip(shape)
                .drawBehind {
                    drawGlassBacking(hero.current, s, at.x, at.y)
                    drawRect(Tokens.Palette.surface.copy(alpha = PANEL_OPACITY))
                }
                .border(s.dp(Tokens.Border.thin), Tokens.Palette.glassEdge, shape)
                .verticalScroll(rememberScrollState())
                .padding(s.dp(Tokens.Space.s3))
        ) {
            state.panelEntries.forEachIndexed { i, entry ->
                val selected = i == state.panelIndex
                val view = remember { BringIntoViewRequester() }
                LaunchedEffect(selected) { if (selected) view.bringIntoView() }
                Column(Modifier.fillMaxWidth().bringIntoViewRequester(view)) {
                    when (entry) {
                        PanelEntry.TvSettings ->
                            SettingsItem(stringResource(R.string.pill_tv_settings), selected)
                        PanelEntry.CouchSettings ->
                            SettingsItem(stringResource(R.string.pill_couch_settings), selected)
                        PanelEntry.Library ->
                            SettingsItem(stringResource(R.string.browse_title), selected)
                        is PanelEntry.Input -> {
                            if (i == FIRST_INPUT) {
                                Spacer(Modifier.height(s.dp(Tokens.Space.s3)))
                                CText(
                                    stringResource(R.string.pill_inputs),
                                    Tokens.Type.sm,
                                    Tokens.Palette.textMuted,
                                    modifier =
                                        Modifier.padding(
                                            start = s.dp(Tokens.Space.s6),
                                            bottom = s.dp(Tokens.Space.s2),
                                        ),
                                )
                            }
                            val input = entry.input
                            InputItem(
                                input.display,
                                input.kind,
                                selected,
                                trailing =
                                    when (input.signal) {
                                        InputSignal.DISCONNECTED ->
                                            stringResource(R.string.input_no_signal)
                                        InputSignal.STANDBY ->
                                            stringResource(R.string.input_standby)
                                        else -> null
                                    },
                                dim = input.signal == InputSignal.DISCONNECTED,
                            )
                        }
                    }
                }
            }
            if (state.inputError) {
                Spacer(Modifier.height(s.dp(Tokens.Space.s3)))
                CText(
                    stringResource(R.string.input_error),
                    Tokens.Type.sm,
                    Tokens.Palette.textMuted,
                    modifier = Modifier.padding(horizontal = s.dp(Tokens.Space.s6)),
                )
            }
        }
    }
}

/**
 * Share of the height available under the pill: it ends above the first content row (which starts
 * at about two thirds of the screen).
 */
private const val PANEL_MAX_HEIGHT = 0.55f

/** The two settings and "Mi lista y buscar" come first; the inputs start at this entry. */
private const val FIRST_INPUT = 3

/** Panel width in tile-card widths (room for "Juego · HDMI 2" and "En espera"). */
private const val PANEL_WIDTH = 1.5f
