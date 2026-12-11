package dev.ponytojas.couch.core

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkAndLaunchTest {
    @Test
    fun classifiesSyntheticLinks() {
        assertEquals(LinkKind.EMPTY, LinkClassifier.classify(null))
        assertEquals(LinkKind.EMPTY, LinkClassifier.classify("  "))
        assertEquals(
            LinkKind.INTENT_SCHEME,
            LinkClassifier.classify("intent:#Intent;component=com.example.app/.Main;S.id=abc;end"),
        )
        assertEquals(
            LinkKind.INTENT_SCHEME,
            LinkClassifier.classify("http://www.example.com/title/1#Intent;component=a/.B;end"),
        )
        assertEquals(LinkKind.HTTP, LinkClassifier.classify("https://play.example.com/video/1"))
        assertEquals(LinkKind.OTHER, LinkClassifier.classify("content://x/1"))
    }

    @Test
    fun rtveLegacyRedirectsOnlyWhenNewInstalled() {
        val both = setOf(LaunchPolicy.LEGACY_RTVE, LaunchPolicy.NEW_RTVE)
        assertEquals(
            LaunchPolicy.NEW_RTVE,
            LaunchPolicy.targetPackage(LaunchPolicy.LEGACY_RTVE, both),
        )
        assertEquals(
            LaunchPolicy.LEGACY_RTVE,
            LaunchPolicy.targetPackage(LaunchPolicy.LEGACY_RTVE, setOf(LaunchPolicy.LEGACY_RTVE)),
        )
        assertEquals("com.other", LaunchPolicy.targetPackage("com.other", both))
        assertTrue(LaunchPolicy.hiddenByPolicy(LaunchPolicy.LEGACY_RTVE, both))
        assertFalse(LaunchPolicy.hiddenByPolicy(LaunchPolicy.NEW_RTVE, both))
    }

    @Test
    fun contentFlagsAreNewTaskClearTask() {
        assertEquals(0x10008000, LaunchPolicy.CONTENT_FLAGS)
        assertEquals(0, LaunchPolicy.CONTENT_FLAGS and Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    @Test
    fun grantFlagsAreStripped() {
        val dirty =
            LaunchPolicy.CONTENT_FLAGS or
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        assertEquals(LaunchPolicy.CONTENT_FLAGS, LaunchPolicy.stripGrantFlags(dirty))
    }

    @Test
    fun packageMustMatch() {
        assertTrue(LaunchPolicy.mayLaunch("a.b", "a.b"))
        assertFalse(LaunchPolicy.mayLaunch("c.d", "a.b"))
        assertFalse(LaunchPolicy.mayLaunch(null, "a.b"))
    }
}
