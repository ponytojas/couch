package dev.ponytojas.couch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import dev.ponytojas.couch.R
import dev.ponytojas.couch.data.MarkKind
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.rememberImage
import dev.ponytojas.couch.tmdb.KeyState
import kotlin.math.roundToInt

private const val SHEET_PICTURE_CARDS = 1.75f
private const val SYNOPSIS_LINES = 6
private const val CAST_LINES = 2
private const val SKELETON_ALPHA = 0.6f
private const val SKELETON_LINES = 4
private const val SHEET_COLUMNS = 2

/** Resting buttons keep a faint body, so they read as buttons. */
private const val BUTTON_REST_ALPHA = 0.35f

/**
 * The glass sheet of a ↑-row card (long OK): its picture on the left; logo or title, one metadata
 * line, the synopsis, the cast and two buttons on the right. Until TMDB answers the text is a
 * static skeleton (no spinner); without details it shows what the card knows and says why.
 */
@Composable
internal fun DetailSheet(state: HomeState, d: DetailState) {
    val s = LocalScale.current
    val t = d.target
    val shape = RoundedCornerShape(s.dp(Tokens.Radius.xl))
    Box(
        Modifier.fillMaxSize().background(Tokens.Palette.scrim),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.width(s.dp(Tokens.Layout.maxWidth - 2 * Tokens.Layout.safeX))
                .clip(shape)
                .background(Tokens.Palette.surface.copy(alpha = PANEL_OPACITY), shape)
                .border(s.dp(Tokens.Border.thin), Tokens.Palette.glassEdge, shape)
                .padding(s.dp(Tokens.Space.s12)),
            horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s12)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Picture(t)
            Column(Modifier.weight(1f)) {
                Heading(t)
                val details = (d.load as? DetailLoad.Ready)?.details
                val meta = details?.metaLine ?: t.e?.metaLine
                meta?.let {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
                    CText(it, Tokens.Type.sm, Tokens.Palette.text)
                }
                t.progressLine?.let {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    CText(it, Tokens.Type.sm, Tokens.Palette.textMuted)
                }
                if (d.card == null) {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    CText(
                        stringResource(R.string.detail_nowhere),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                }
                Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                when (d.load) {
                    DetailLoad.Loading -> Skeleton()
                    DetailLoad.Unavailable ->
                        CText(
                            stringResource(
                                if (state.tmdbState == KeyState.NONE) R.string.detail_no_key
                                else R.string.detail_failed
                            ),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                            maxLines = 2,
                        )
                    is DetailLoad.Ready -> {
                        d.load.details.overview?.let {
                            CText(
                                it,
                                Tokens.Type.md,
                                Tokens.Palette.text,
                                maxLines = SYNOPSIS_LINES,
                            )
                        }
                        if (d.load.details.cast.isNotEmpty()) {
                            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
                            CText(
                                stringResource(
                                    R.string.detail_cast,
                                    d.load.details.cast.joinToString(", "),
                                ),
                                Tokens.Type.sm,
                                Tokens.Palette.textMuted,
                                maxLines = CAST_LINES,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(s.dp(Tokens.Space.s8)))
                // Two fixed columns: a label that changes with its mark never moves the others.
                Column(verticalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s3))) {
                    state.sheetRows(d).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s3))) {
                            row.forEach {
                                SheetButton(
                                    label(it, t, state.markOf(t)),
                                    it == d.button,
                                    Modifier.weight(1f),
                                )
                            }
                            if (row.size < SHEET_COLUMNS) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

/** What pressing the button does now: a mark already set offers to take it back. */
@Composable
private fun label(action: SheetAction, t: DetailTarget, mark: MarkKind?): String =
    when (action) {
        SheetAction.OPEN ->
            t.app?.label?.let { stringResource(R.string.detail_open_in, it) }
                ?: stringResource(R.string.detail_open)
        SheetAction.SAVE ->
            stringResource(
                if (mark == MarkKind.SAVED) R.string.detail_saved else R.string.detail_save
            )
        SheetAction.SEEN ->
            stringResource(
                if (mark == MarkKind.SEEN) R.string.detail_seen else R.string.detail_mark_seen
            )
        SheetAction.DISMISS ->
            stringResource(
                if (mark == MarkKind.DISMISSED) R.string.detail_dismissed
                else R.string.detail_dismiss
            )
        SheetAction.CLOSE -> stringResource(R.string.detail_close)
    }

/** The card's picture at 16:9, decoded at its own size. */
@Composable
private fun Picture(t: DetailTarget) {
    val s = LocalScale.current
    val w = Tokens.Layout.tileCard.w * SHEET_PICTURE_CARDS
    val h = Tokens.Layout.tileCard.h * SHEET_PICTURE_CARDS
    val bmp = rememberImage(t.art, s.pxInt(w), s.pxInt(h))
    Canvas(Modifier.size(s.dp(w), s.dp(h)).clip(RoundedCornerShape(s.dp(Tokens.Radius.lg)))) {
        drawRect(Tokens.Palette.surfaceRaised)
        bmp?.let {
            drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
        }
    }
}

/** The logo (aspect kept in the hero's logo box) or, without one, the name in bold display type. */
@Composable
private fun Heading(t: DetailTarget) {
    val logo = rememberLogo(t.logo)
    if (logo.bmp != null) {
        Logo(logo.bmp)
    } else {
        CText(
            t.title,
            Tokens.Type.xl,
            Tokens.Palette.text,
            weight = Tokens.Type.weight_bold,
            maxLines = 2,
            display = true,
        )
    }
}

/** Static placeholder lines where the synopsis goes: no motion, nothing to read until it lands. */
@Composable
private fun Skeleton() {
    val s = LocalScale.current
    Column(verticalArrangement = Arrangement.spacedBy(s.dp(Tokens.Space.s3))) {
        repeat(SKELETON_LINES) { i ->
            Box(
                Modifier.fillMaxWidth(if (i == SKELETON_LINES - 1) SKELETON_LAST else 1f)
                    .height(s.dp(Tokens.Space.s4))
                    .background(
                        Tokens.Palette.surfaceRaised.copy(alpha = SKELETON_ALPHA),
                        RoundedCornerShape(s.dp(Tokens.Radius.full)),
                    )
            )
        }
    }
}

private const val SKELETON_LAST = 0.6f

@Composable
private fun SheetButton(label: String, selected: Boolean, modifier: Modifier = Modifier) {
    val s = LocalScale.current
    Row(
        modifier
            .height(s.dp(Tokens.Space.s16))
            .background(
                Tokens.Palette.surfaceRaised.copy(alpha = if (selected) 1f else BUTTON_REST_ALPHA),
                RoundedCornerShape(s.dp(Tokens.Radius.md)),
            )
            .padding(horizontal = s.dp(Tokens.Space.s6)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Selected state: the small accent mark, as in the settings lists.
        AccentMark(selected)
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        CText(
            label,
            Tokens.Type.md,
            if (selected) Tokens.Palette.text else Tokens.Palette.textMuted,
            weight = if (selected) Tokens.Type.weight_medium else Tokens.Type.weight_regular,
        )
    }
}
