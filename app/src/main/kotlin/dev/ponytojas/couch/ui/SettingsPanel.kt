package dev.ponytojas.couch.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import dev.ponytojas.couch.R
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.tmdb.KeyState

private const val PANEL_CARDS = 3f

/** Share of the screen height the panel may take before it scrolls. */
private const val PANEL_MAX_HEIGHT = 0.9f

/** Near-opaque: nothing behind the panel (cards, hero title) may show through the text. */
internal const val PANEL_OPACITY = 0.96f

/** The centred overlay panel (the second glass layer) with its title; scrolls when too tall. */
@Composable
internal fun GlassPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    val s = LocalScale.current
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Tokens.Palette.scrim),
        contentAlignment = Alignment.Center,
    ) {
        // The panel never outgrows the screen: it scrolls to keep the selected row in view.
        val shape = RoundedCornerShape(s.dp(Tokens.Radius.xl))
        Column(
            Modifier.width(s.dp(Tokens.Layout.tileCard.w * PANEL_CARDS))
                .heightIn(max = maxHeight * PANEL_MAX_HEIGHT)
                .clip(shape)
                .background(Tokens.Palette.surface.copy(alpha = PANEL_OPACITY), shape)
                .border(s.dp(Tokens.Border.thin), Tokens.Palette.glassEdge, shape)
                .padding(vertical = s.dp(Tokens.Space.s12))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = s.dp(Tokens.Space.s12))
        ) {
            CText(
                title,
                Tokens.Type.xl,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
            content()
        }
    }
}

/** Hidden apps, recommendations, TMDB key, rotation, TV inputs. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsPanel(state: HomeState) {
    val s = LocalScale.current
    GlassPanel(stringResource(R.string.panel_title)) {
        CText(
            stringResource(R.string.panel_hidden_apps),
            Tokens.Type.sm,
            Tokens.Palette.textMuted,
        )
        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
        if (state.hiddenApps.isEmpty()) {
            CText(
                stringResource(R.string.panel_no_hidden),
                Tokens.Type.md,
                Tokens.Palette.text,
            )
        }
        val rows = state.settingsRows
        rows.forEachIndexed { i, row ->
            when (row) {
                SettingsRow.TmdbKey -> {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                    CText(
                        stringResource(R.string.panel_tmdb),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    CText(
                        stringResource(tmdbStatus(state.tmdbState)),
                        Tokens.Type.sm,
                        Tokens.Palette.text,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                }
                SettingsRow.Rotation -> {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                    CText(
                        stringResource(R.string.panel_rotation),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                }
                SettingsRow.Idle -> {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                    CText(
                        stringResource(R.string.panel_idle),
                        Tokens.Type.sm,
                        Tokens.Palette.textMuted,
                    )
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                }
                is SettingsRow.Input ->
                    if (i == 0 || rows[i - 1] !is SettingsRow.Input) {
                        Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                        CText(
                            stringResource(R.string.panel_inputs),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                        )
                        Spacer(Modifier.height(s.dp(Tokens.Space.s1)))
                        CText(
                            stringResource(R.string.panel_inputs_help),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                            maxLines = 2,
                        )
                        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    }
                is SettingsRow.Recommend ->
                    if (i == 0 || rows[i - 1] !is SettingsRow.Recommend) {
                        Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                        CText(
                            stringResource(R.string.panel_recs),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                        )
                        Spacer(Modifier.height(s.dp(Tokens.Space.s1)))
                        CText(
                            stringResource(R.string.panel_recs_help),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                            maxLines = 2,
                        )
                        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    }
                is SettingsRow.Restore,
                is SettingsRow.Unhide -> Unit
            }
            val label =
                when (row) {
                    is SettingsRow.Input -> ""
                    is SettingsRow.Unhide -> stringResource(R.string.panel_show_app, row.app.label)
                    is SettingsRow.Recommend -> row.app.label
                    is SettingsRow.Restore -> stringResource(R.string.panel_restore, row.count)
                    SettingsRow.TmdbKey -> stringResource(R.string.panel_tmdb_enter)
                    SettingsRow.Rotation ->
                        if (state.rotationSeconds == 0) stringResource(R.string.panel_rotation_off)
                        else stringResource(R.string.panel_rotation_every, state.rotationSeconds)
                    SettingsRow.Idle ->
                        if (state.idleMinutes == 0) stringResource(R.string.panel_idle_off)
                        else stringResource(R.string.panel_idle_after, state.idleMinutes)
                }
            val selected = i == state.settingsIndex
            val view = remember { BringIntoViewRequester() }
            LaunchedEffect(selected) { if (selected) view.bringIntoView() }
            Box(Modifier.bringIntoViewRequester(view)) {
                if (row is SettingsRow.Input) {
                    val input = row.input
                    InputItem(
                        input.display,
                        input.kind,
                        selected,
                        trailing =
                            if (input.hidden) stringResource(R.string.input_hidden) else null,
                        dim = input.hidden,
                        note = if (input.name != input.systemLabel) input.systemLabel else null,
                    )
                } else {
                    SettingsItem(
                        label,
                        selected,
                        trailing =
                            (row as? SettingsRow.Recommend)?.let {
                                stringResource(
                                    if (it.on) R.string.panel_rec_on else R.string.panel_rec_off
                                )
                            },
                    )
                }
            }
        }
        Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
        CText(stringResource(R.string.panel_back), Tokens.Type.sm, Tokens.Palette.textMuted)
    }
}

@Composable
internal fun SettingsItem(label: String, selected: Boolean, trailing: String? = null) {
    val s = LocalScale.current
    Row(
        Modifier.fillMaxWidth()
            .height(s.dp(Tokens.Space.s20))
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
        CText(
            label,
            Tokens.Type.md,
            if (selected) Tokens.Palette.text else Tokens.Palette.textMuted,
            weight = if (selected) Tokens.Type.weight_medium else Tokens.Type.weight_regular,
            modifier = if (trailing == null) Modifier else Modifier.weight(1f),
        )
        trailing?.let { CText(it, Tokens.Type.sm, Tokens.Palette.textMuted) }
    }
}

/** Selected state: a small accent mark, not a fill or a ring. */
@Composable
internal fun AccentMark(selected: Boolean) {
    val s = LocalScale.current
    Box(
        Modifier.size(s.dp(Tokens.Space.s3))
            .background(
                if (selected) Tokens.Palette.accent else Tokens.Palette.surface.copy(alpha = 0f),
                RoundedCornerShape(s.dp(Tokens.Radius.full)),
            )
    )
}

private fun tmdbStatus(state: KeyState?) =
    when (state) {
        null -> R.string.panel_tmdb_checking
        KeyState.NONE -> R.string.panel_tmdb_none
        KeyState.VALID -> R.string.panel_tmdb_valid
        KeyState.INVALID -> R.string.panel_tmdb_invalid
        KeyState.OFFLINE -> R.string.panel_tmdb_offline
    }
