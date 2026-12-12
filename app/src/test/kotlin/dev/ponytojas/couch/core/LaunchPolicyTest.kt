package dev.ponytojas.couch.core
class ArtPolicyTest {
    @org.junit.Test
    fun youtubeIsLowResAndOthersAreNot() {
        org.junit.Assert.assertTrue(ArtPolicy.lowRes("com.google.android.youtube.tv"))
        org.junit.Assert.assertFalse(ArtPolicy.lowRes("com.netflix.ninja"))
        org.junit.Assert.assertFalse(ArtPolicy.lowRes(null))
    }
}
