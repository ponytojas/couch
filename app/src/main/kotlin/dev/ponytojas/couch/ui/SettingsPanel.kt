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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.ponytojas.couch.gen.Tokens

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
                "Settings",
                Tokens.Type.xl,
                Tokens.Palette.text,
                weight = Tokens.Type.weight_bold,
                display = true,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
            CText("Hidden apps", Tokens.Type.sm, Tokens.Palette.textMuted)
            Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
            if (state.hiddenApps.isEmpty()) {
                CText(
                    "No hidden apps. Hide one with Menu while editing the grid.",
                    Tokens.Type.md,
                    Tokens.Palette.text,
                )
            }
            val rows = state.settingsRows
            rows.forEachIndexed { i, row ->
                if (row is SettingsRow.SwitchLauncher) {
                    Spacer(Modifier.height(s.dp(Tokens.Space.s6)))
                    CText("Launcher", Tokens.Type.sm, Tokens.Palette.textMuted)
                    Spacer(Modifier.height(s.dp(Tokens.Space.s2)))
                }
                val label =
                    when (row) {
                        is SettingsRow.Unhide -> "Show ${row.app.label}"
                        SettingsRow.SwitchLauncher -> "Switch to another launcher"
                    }
                SettingsItem(label, selected = i == state.settingsIndex)
            }
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText(
                "If that does not work, run scripts/home.sh at4k from a computer.",
                Tokens.Type.sm,
                Tokens.Palette.textMuted,
                maxLines = 2,
            )
            Spacer(Modifier.height(s.dp(Tokens.Space.s4)))
            CText("Back closes this panel.", Tokens.Type.sm, Tokens.Palette.textMuted)
        }
    }
}

@Composable
private fun SettingsItem(label: String, selected: Boolean) {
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
