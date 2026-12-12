package dev.ponytojas.couch.ui

import dev.ponytojas.couch.gen.Tokens

/** Sizes derived from the tokens, in canvas px (1920x1080). */
object Metrics {
    /** App icon: six across inside the dock, 252 x 142 (16:9 Android banners). */
    val appW = Tokens.Layout.tileApp.w
    val appH = Tokens.Layout.tileApp.h

    /** Shelf card (Continue Watching), 16:9. */
    val cardW = Tokens.Layout.tileCard.w
    val cardH = Tokens.Layout.tileCard.h

    /** Left edge of the first icon: the dock inset plus its padding (also the safe keyline). */
    val gridLeft = Tokens.Layout.dockInsetX + Tokens.Layout.dockPad

    /** Top of the first row of icons: inside the dock panel. */
    val gridTop = Tokens.Layout.dockTop + Tokens.Layout.dockPad

    /** The dock panel: one slab behind the first row. */
    val dockW = Tokens.Layout.maxWidth - 2 * Tokens.Layout.dockInsetX
    val dockH = appH + 2 * Tokens.Layout.dockPad

    /** One line of a focus label (type.scale.sm). */
    val labelLine = Tokens.Type.sm * Tokens.Type.lineHeight_tight

    private fun overhang(h: Float) = h * (Tokens.Motion.focusScale - 1f) / 2f

    val appOverhang = overhang(appH)
    val cardOverhang = overhang(cardH)

    /** Space a focus label needs under an icon: lift overhang, gap, one line. */
    val appLabelSlot = appOverhang + Tokens.Space.s3 + labelLine

    /** One row down: how far the dock steps when the content row appears (a grid pitch). */
    val dockStep = appH + Tokens.Space.s20

    /** Top of the cards: just above the stepped-down dock, with the lifted card clear of it. */
    val cardTop = Tokens.Layout.dockTop + dockStep - Tokens.Space.s8 - cardOverhang - cardH
}
