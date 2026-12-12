package dev.ponytojas.couch.core

import android.content.Intent

/** Pure launch decisions measured in Phase 0 (see STATUS.md, deep-link probes). */
object LaunchPolicy {
    const val LEGACY_RTVE = "com.rtve.androidtv"
    const val NEW_RTVE = "rtve.tablet.android"

    private const val GRANT_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

    /**
     * Opening an app from the dock or grid: always its start screen, even if its task was left
     * inside a show. Like content, the background process is killed first (Prime Video crashes on
     * CLEAR_TASK while its process lives).
     */
    const val APP_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

    /** Opening content: the target's background process is killed first, then a fresh task. */
    const val CONTENT_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

    /**
     * Package a link must run in: the legacy RTVE app is replaced by the new one when installed.
     */
    fun targetPackage(programPackage: String, installed: Set<String>): String =
        if (programPackage == LEGACY_RTVE && NEW_RTVE in installed) NEW_RTVE else programPackage

    /** The legacy RTVE app is hidden from the grid once the new one is installed. */
    fun hiddenByPolicy(pkg: String, installed: Set<String>): Boolean =
        pkg == LEGACY_RTVE && NEW_RTVE in installed

    fun stripGrantFlags(flags: Int): Int = flags and GRANT_FLAGS.inv()

    /** A link may only run when it resolves into the expected package. */
    fun mayLaunch(resolvedPackage: String?, expected: String): Boolean = resolvedPackage == expected
}

/**
 * Apps whose Continue Watching art is a low-resolution video thumbnail. They never head the screen
 * with it (the previous picture stays, only the title changes) and are not looked up on TMDB; their
 * cards keep the thumbnail at card size.
 */
object ArtPolicy {
    val LOW_RES: Set<String> =
        setOf("com.google.android.youtube.tv", "com.google.android.youtube.tvmusic")

    fun lowRes(pkg: String?) = pkg != null && pkg in LOW_RES
}
