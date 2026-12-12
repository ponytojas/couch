package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvInputsTest {
    private val ext = "com.sony.dtv.tvinput.external/.ExternalTvInputService"
    private val tun = "com.sony.dtv.tvinput.tuner/.DvbTerrCableInputService/HW0"

    private fun hdmi(n: Int, signal: InputSignal = InputSignal.CONNECTED, parent: String? = null) =
        SystemInput("$ext/HW$n", "HDMI $n", InputKind.HDMI, signal, parent)

    @Test
    fun tunerFirstThenPassthroughInSystemOrder() {
        val system =
            listOf(
                hdmi(2),
                SystemInput(tun, "TV", InputKind.LIVE_TV, InputSignal.CONNECTED),
                hdmi(3),
            )
        val list = InputList.merge(system, emptyMap())
        assertEquals(listOf(tun, "$ext/HW2", "$ext/HW3"), list.map { it.id })
    }

    @Test
    fun onlyOneTunerPreferringOneWithChannels() {
        val a = SystemInput("a", "A", InputKind.LIVE_TV, InputSignal.CONNECTED)
        val b = SystemInput("b", "B", InputKind.LIVE_TV, InputSignal.CONNECTED, hasChannels = true)
        assertEquals(listOf("b"), InputList.collapse(listOf(a, b)).map { it.id })
        assertEquals(listOf("a"), InputList.collapse(listOf(a)).map { it.id })
    }

    @Test
    fun cecDeviceReplacesItsPortInput() {
        val port = hdmi(5)
        val device =
            SystemInput(
                "$ext/HDMI400004",
                "PlayStation 4",
                InputKind.HDMI,
                InputSignal.CONNECTED,
                parentId = port.id,
            )
        val ids = InputList.collapse(listOf(hdmi(2), port, device)).map { it.id }
        assertEquals(listOf("$ext/HW2", "$ext/HDMI400004"), ids)
    }

    @Test
    fun customNameOverridesSystemLabelAndHiddenIsKept() {
        val list =
            InputList.merge(
                listOf(hdmi(2), hdmi(3)),
                mapOf(
                    "$ext/HW2" to InputOverride(name = "Xbox"),
                    "$ext/HW3" to InputOverride(hidden = true),
                ),
            )
        assertEquals("Xbox", list[0].name)
        assertEquals("HDMI 2", list[0].systemLabel)
        assertEquals("HDMI 3", list[1].name)
        assertTrue(list[1].hidden)
        assertEquals(listOf("$ext/HW2"), InputList.visible(list).map { it.id })
    }

    @Test
    fun signalIsCarriedThrough() {
        val list = InputList.merge(listOf(hdmi(4, InputSignal.DISCONNECTED)), emptyMap())
        assertEquals(InputSignal.DISCONNECTED, list.single().signal)
    }

    @Test
    fun overridesRoundTripAndDropDefaults() {
        val m =
            mapOf(
                "a/.B/HW1" to InputOverride(name = "Consola", hidden = true),
                "c" to InputOverride(),
                "d" to InputOverride(hidden = true),
            )
        val back = InputOverrides.decode(InputOverrides.encode(m))
        assertEquals(setOf("a/.B/HW1", "d"), back.keys)
        assertEquals(InputOverride("Consola", true), back["a/.B/HW1"])
        assertNull(back["d"]?.name)
    }

    @Test
    fun decodeSkipsGarbage() {
        assertTrue(InputOverrides.decode("").isEmpty())
        assertTrue(InputOverrides.decode("only-id\nx\t1").isEmpty())
    }

    @Test
    fun namesAreCleaned() {
        assertEquals("Xbox", InputOverrides.clean("  Xbox\t\n"))
        assertNull(InputOverrides.clean("   "))
        assertNull(InputOverrides.clean(null))
        assertEquals(InputOverrides.MAX_NAME, InputOverrides.clean("x".repeat(100))!!.length)
    }

    @Test
    fun inputsTheSystemNoLongerListsAreDropped() {
        // A CEC device that was switched off keeps its saved name, but is not listed.
        val m = mapOf("gone" to InputOverride(name = "Consola"), "$ext/HW2" to InputOverride())
        val list = InputList.merge(listOf(hdmi(2)), m)
        assertEquals(listOf("$ext/HW2"), list.map { it.id })
    }

    @Test
    fun passthroughUriMatchesTvContractEncoding() {
        // Port input id as probed on the TV (2026-12-11, switched correctly).
        assertEquals(
            "content://android.media.tv/passthrough/" +
                "com.sony.dtv.tvinput.external%2F.ExternalTvInputService%2FHW3",
            InputLaunch.passthroughUri("com.sony.dtv.tvinput.external/.ExternalTvInputService/HW3"),
        )
    }

    @Test
    fun launchUris() {
        assertEquals(
            "content://android.media.tv/channel/42",
            InputLaunch.uriFor(InputKind.LIVE_TV, tun, 42L),
        )
        assertNull(InputLaunch.uriFor(InputKind.LIVE_TV, tun, null))
        assertEquals(
            InputLaunch.passthroughUri("x"),
            InputLaunch.uriFor(InputKind.HDMI, "x", null),
        )
        assertEquals(0x14000000, InputLaunch.FLAGS)
    }

    private fun named(n: Int, label: String) =
        SystemInput("$ext/HW$n", label, InputKind.HDMI, InputSignal.CONNECTED, port = n)

    @Test
    fun sameLabelOnTwoPortsGetsThePortAppended() {
        val list =
            InputList.merge(
                listOf(named(2, "Juego"), named(3, "XBOX"), named(4, "Juego")),
                emptyMap(),
            )
        assertEquals(listOf("Juego · HDMI 2", "XBOX", "Juego · HDMI 4"), list.map { it.display })
        assertEquals(listOf("Juego", "XBOX", "Juego"), list.map { it.name })
    }

    @Test
    fun aCustomNameMeansNoSuffix() {
        val m = mapOf("$ext/HW4" to InputOverride(name = "Switch"))
        val list = InputList.merge(listOf(named(2, "Juego"), named(4, "Juego")), m)
        assertEquals(listOf("Juego", "Switch"), list.map { it.display })
    }
}
