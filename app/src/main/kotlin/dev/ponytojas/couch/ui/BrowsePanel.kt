package dev.ponytojas.couch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import dev.ponytojas.couch.R
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.img.rememberImage
import dev.ponytojas.couch.tmdb.Tmdb
import kotlin.math.roundToInt

/**
 * "Mi lista" and the search share one panel: the search entry first, then the saved titles or, once
 * something was searched, its results. Each title says where it plays; OK opens its sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrowsePanel(state: HomeState) {
    val s = LocalScale.current
    val search = state.search
    GlassPanel(stringResource(R.string.browse_title)) {
        state.browseRows.forEachIndexed { i, row ->
            val selected = i == state.browseIndex
            val view = remember { BringIntoViewRequester() }
            LaunchedEffect(selected) { if (selected) view.bringIntoView() }
            Box(Modifier.bringIntoViewRequester(view)) {
                when (row) {
                    BrowseRow.Search ->
                        SettingsItem(stringResource(R.string.browse_search), selected)
                    is BrowseRow.Title -> TitleRow(row, selected)
                }
            }
            if (i == 0) {
                Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                CText(
                    if (search == null) stringResource(R.string.browse_saved)
                    else stringResource(R.string.browse_results, search.query),
                    Tokens.Type.sm,
                    Tokens.Palette.textMuted,
                )
                Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
            }
        }
        val note =
            when {
                !state.canSearch -> R.string.browse_no_key
                search == null && state.browseRows.size == 1 -> R.string.browse_empty
                search == null -> null
                search.failed -> R.string.browse_failed
                search.results == null -> R.string.browse_searching
                search.results.isEmpty() -> R.string.browse_none
                else -> null
            }
        note?.let { CText(stringResource(it), Tokens.Type.md, Tokens.Palette.text, maxLines = 2) }
        Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
        CText(
            stringResource(if (search == null) R.string.panel_back else R.string.browse_back),
            Tokens.Type.sm,
            Tokens.Palette.textMuted,
        )
    }
}

/** Picture, name and year, and at the right end the app that plays it. */
@Composable
private fun TitleRow(row: BrowseRow.Title, selected: Boolean) {
    val s = LocalScale.current
    val ink = if (selected) Tokens.Palette.text else Tokens.Palette.textMuted
    Row(
        Modifier.fillMaxWidth()
            .height(s.dp(Tokens.Space.s20 + 2 * Tokens.Space.s2))
            .background(
                if (selected) Tokens.Palette.surfaceRaised
                else Tokens.Palette.surface.copy(alpha = 0f),
                RoundedCornerShape(s.dp(Tokens.Radius.md)),
            )
            .padding(horizontal = s.dp(Tokens.Space.s6)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccentMark(selected)
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        val h = Tokens.Space.s20
        val w = h * Tokens.Layout.tileCard.w / Tokens.Layout.tileCard.h
        val art =
            rememberImage(
                row.e.backdrop?.let { ImageSrc.Uri(Tmdb.thumbUrl(it)) },
                s.pxInt(w),
                s.pxInt(h),
            )
        Canvas(Modifier.size(s.dp(w), s.dp(h)).clip(RoundedCornerShape(s.dp(Tokens.Radius.sm)))) {
            drawRect(Tokens.Palette.surfaceRaised)
            art?.let {
                drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            }
        }
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        Column(Modifier.weight(1f)) {
            CText(
                row.e.title,
                Tokens.Type.md,
                ink,
                weight = if (selected) Tokens.Type.weight_medium else Tokens.Type.weight_regular,
            )
            row.e.metaLine?.let { CText(it, Tokens.Type.sm, Tokens.Palette.textMuted) }
        }
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        CText(
            row.app?.label ?: stringResource(R.string.browse_nowhere),
            Tokens.Type.sm,
            if (row.app != null) Tokens.Palette.text else Tokens.Palette.textMuted,
        )
    }
}
