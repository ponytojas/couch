package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsoleWatchTest {
    private val min = 60_000L

    private fun input(
        id: String,
        power: InputSignal,
        name: String = id,
        hidden: Boolean = false,
        kind: InputKind = InputKind.HDMI,
    ) = TvInput(id, name, name, kind, InputSignal.CONNECTED, hidden, power = power)

    private val on = InputSignal.CONNECTED
    private val standby = InputSignal.STANDBY

    @Test
    fun firstListIsOnlyTheBaseline() {
        val w = ConsoleWatch()
        assertTrue(w.update(listOf(input("ps4", on)), 0).isEmpty())
        assertTrue(w.update(listOf(input("ps4", on)), 1000).isEmpty())
    }

    @Test
    fun standbyToOnMakesACardAndOffRemovesIt() {
        val w = ConsoleWatch()
        w.update(listOf(input("ps4", standby)), 0)
        assertEquals(listOf("ps4"), w.update(listOf(input("ps4", on)), 5).map { it.inputId })
        assertTrue(w.update(listOf(input("ps4", standby)), 10).isEmpty())
    }

    @Test
    fun disconnectedAndAbsentAlsoCount() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", InputSignal.DISCONNECTED), input("x", on)), 0)
        val cards = w.update(listOf(input("a", on), input("x", on), input("b", on)), 5)
        assertEquals(setOf("a", "b"), cards.map { it.inputId }.toSet())
    }

    @Test
    fun unknownToOnIsNotATransition() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", InputSignal.UNKNOWN)), 0)
        assertTrue(w.update(listOf(input("a", on)), 5).isEmpty())
    }

    @Test
    fun hiddenInputsNeverGetACard() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby, hidden = true)), 0)
        assertTrue(w.update(listOf(input("a", on, hidden = true)), 5).isEmpty())
    }

    @Test
    fun hidingRemovesAnExistingCard() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby)), 0)
        w.update(listOf(input("a", on)), 5)
        assertTrue(w.update(listOf(input("a", on, hidden = true)), 6).isEmpty())
    }

    @Test
    fun onlyHdmiInputsCount() {
        val w = ConsoleWatch()
        w.update(listOf(input("t", standby, kind = InputKind.OTHER)), 0)
        assertTrue(w.update(listOf(input("t", on, kind = InputKind.OTHER)), 5).isEmpty())
    }

    @Test
    fun expiresAfterTenMinutes() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby)), 0)
        w.update(listOf(input("a", on)), 100)
        assertEquals(100 + 10 * min, w.deadline())
        assertEquals(1, w.expire(100 + 10 * min - 1).size)
        assertTrue(w.expire(100 + 10 * min).isEmpty())
        assertNull(w.deadline())
    }

    @Test
    fun expiryAlsoAppliesOnUpdate() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby)), 0)
        w.update(listOf(input("a", on)), 0)
        assertTrue(w.update(listOf(input("a", on)), 10 * min).isEmpty())
    }

    @Test
    fun dismissedCardStaysGoneUntilTheNextPowerOn() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby)), 0)
        w.update(listOf(input("a", on)), 5)
        assertTrue(w.dismiss("a").isEmpty())
        assertTrue(w.update(listOf(input("a", on)), 6).isEmpty())
        w.update(listOf(input("a", standby)), 7)
        assertEquals(1, w.update(listOf(input("a", on)), 8).size)
    }

    @Test
    fun newestIsFirstAndNamesFollowTheCustomName() {
        val w = ConsoleWatch()
        w.update(listOf(input("a", standby), input("b", standby)), 0)
        w.update(listOf(input("a", on), input("b", standby)), 5)
        w.update(listOf(input("a", on), input("b", on)), 6)
        val shown =
            w.visible(
                listOf(input("a", on, name = "PlayStation 4"), input("b", on, name = "Mi Xbox"))
            )
        assertEquals(listOf("Mi Xbox", "PlayStation 4"), shown.map { it.second.name })
    }

    @Test
    fun anEmptyListIsAFailedReadNotABaseline() {
        val w = ConsoleWatch()
        w.update(emptyList(), 0)
        w.update(listOf(input("a", on)), 5) // first real list: baseline, no card
        assertTrue(w.update(emptyList(), 6).isEmpty())
        assertTrue(w.update(listOf(input("a", on)), 7).isEmpty()) // still on, nothing new
    }

    @Test
    fun mergeCarriesThePowerOfTheDeviceInput() {
        val cec =
            SystemInput(
                "dev",
                "PlayStation 4",
                InputKind.HDMI,
                InputSignal.CONNECTED,
                parentId = "port",
                port = 4,
                power = InputSignal.STANDBY,
            )
        val port = SystemInput("port", "HDMI 4", InputKind.HDMI, InputSignal.STANDBY, port = 4)
        val merged = InputList.merge(listOf(port, cec), mapOf("dev" to InputOverride("Mi PS4")))
        assertEquals(1, merged.size)
        assertEquals(InputSignal.STANDBY, merged[0].power)
        assertEquals("Mi PS4", merged[0].name)
    }
}
