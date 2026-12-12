package dev.ponytojas.couch.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.ponytojas.couch.R
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.tmdb.KeyState

private const val PANEL_CARDS = 3f

/** Overlay panel (the second glass layer): hidden apps and the way back to another launcher. */
@Composable
fun SettingsPanel(state: HomeState) {
    val s = LocalScale.current
    Box(
        Modifier.fillMaxSize().background(Tokens.Palette.scrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.width(s.dp(Tokens.Layout.tileCard.w * PANEL_CARDS))
                .background(Tokens.Palette.glass, RoundedCornerShape(s.dp(Tokens.Radius.xl)))
                .padding(s.dp(Tokens.Space.s12))
        ) {
            CText(
                stringResource(R.string.panel_title),
                Tokens.Type.xl,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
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
                    SettingsRow.SwitchLauncher -> {
                        Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                        CText(
                            stringResource(R.string.panel_launcher),
                            Tokens.Type.sm,
                            Tokens.Palette.textMuted,
                        )
                        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                    }
                    is SettingsRow.Unhide -> Unit
                }
                val label =
                    when (row) {
                        is SettingsRow.Unhide ->
                            stringResource(R.string.panel_show_app, row.app.label)
                        SettingsRow.TmdbKey -> stringResource(R.string.panel_tmdb_enter)
                        SettingsRow.SwitchLauncher -> stringResource(R.string.panel_switch_launcher)
                    }
                SettingsItem(label, selected = i == state.settingsIndex)
                if (row == SettingsRow.TmdbKey && state.keyEditing) KeyField(state)
            }
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText(
                stringResource(R.string.panel_fallback),
                Tokens.Type.sm,
                Tokens.Palette.textMuted,
                maxLines = 2,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText(stringResource(R.string.panel_back), Tokens.Type.sm, Tokens.Palette.textMuted)
        }
    }
}

@Composable
internal fun SettingsItem(label: String, selected: Boolean) {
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
        // Selected state: a small accent mark, not a fill or a ring.
        Box(
            Modifier.size(s.dp(Tokens.Space.s3))
                .background(
                    if (selected) Tokens.Palette.accent
                    else Tokens.Palette.surface.copy(alpha = 0f),
                    RoundedCornerShape(s.dp(Tokens.Radius.full)),
                )
        )
        Spacer(Modifier.width(s.dp(Tokens.Space.s4)))
        CText(
            label,
            Tokens.Type.md,
            if (selected) Tokens.Palette.text else Tokens.Palette.textMuted,
            weight = if (selected) Tokens.Type.weight_medium else Tokens.Type.weight_regular,
        )
    }
}

private fun tmdbStatus(state: KeyState?) =
    when (state) {
        null -> R.string.panel_tmdb_checking
        KeyState.NONE -> R.string.panel_tmdb_none
        KeyState.VALID -> R.string.panel_tmdb_valid
        KeyState.INVALID -> R.string.panel_tmdb_invalid
        KeyState.OFFLINE -> R.string.panel_tmdb_offline
    }

/** The key is typed here: masked, never logged, stored through [HomeState.submitKey]. */
@Composable
private fun KeyField(state: HomeState) {
    val s = LocalScale.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    Column(Modifier.padding(top = s.dp(Tokens.Space.s2))) {
        BasicTextField(
            value = state.keyDraft,
            onValueChange = { state.keyDraft = it },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
            keyboardActions = KeyboardActions(onDone = { state.submitKey() }),
            textStyle =
                TextStyle(
                    color = Tokens.Palette.text,
                    fontFamily = Inter,
                    fontSize = s.sp(Tokens.Type.md),
                ),
            cursorBrush = SolidColor(Tokens.Palette.accent),
            modifier =
                Modifier.fillMaxWidth()
                    .focusRequester(focus)
                    .background(
                        Tokens.Palette.surfaceRaised,
                        RoundedCornerShape(s.dp(Tokens.Radius.md)),
                    )
                    .padding(horizontal = s.dp(Tokens.Space.s6), vertical = s.dp(Tokens.Space.s4)),
        )
        Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
        CText(
            stringResource(R.string.panel_tmdb_field_hint),
            Tokens.Type.sm,
            Tokens.Palette.textMuted,
        )
    }
}
