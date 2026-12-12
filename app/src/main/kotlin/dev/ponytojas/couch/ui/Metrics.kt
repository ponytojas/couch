package dev.ponytojas.couch.ui

import dev.ponytojas.couch.gen.Tokens

/**
 * Sizes derived from the tokens so the grid and the shelf both fill the keylines (safeX to
 * maxWidth - safeX) and share the right edge. Canvas px (1920x1080).
 */
object Metrics {
    private const val CARD_COLUMNS = 4
    private const val EDGES = 2

    private val inner = Tokens.Layout.maxWidth - EDGES * Tokens.Layout.safeX

    /** App tile: [Tokens.Layout.columns] tiles and their gutters fill the width; height stays. */
    val appW = (inner - (Tokens.Layout.columns - 1) * Tokens.Layout.tileGap) / Tokens.Layout.columns
    val appH = Tokens.Layout.tileApp.h

    /** Shelf card: four cards across the same width, 16:9 as in the token. */
    val cardW = (inner - (CARD_COLUMNS - 1) * Tokens.Layout.tileGap) / CARD_COLUMNS
    val cardH = cardW * Tokens.Layout.tileCard.h / Tokens.Layout.tileCard.w

    /** One line of a focus label (type.scale.sm). */
    val labelLine = Tokens.Type.sm * Tokens.Type.lineHeight_tight

    private fun overhang(h: Float) = h * (Tokens.Motion.focusScale - 1f) / 2f

    val appOverhang = overhang(appH)
    val cardOverhang = overhang(cardH)

    /** Space a focus label needs under a tile: lift overhang, gap, one line. */
    val appLabelSlot = appOverhang + Tokens.Space.s3 + labelLine
    val cardLabelSlot = cardOverhang + Tokens.Space.s3 + labelLine
}
