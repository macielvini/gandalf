package dev.vini.gandalf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    private val allowed = setOf("+5511999990000")

    @Test fun blocksOnlyUnknownIncomingCallsWhileActive() {
        assertTrue(shouldBlock(true, 100, 0, "+5511888880000", allowed))
        assertFalse(shouldBlock(false, 100, 0, "+5511888880000", allowed))
        assertFalse(shouldBlock(true, 100, 200, "+5511888880000", allowed))
        assertFalse(shouldBlock(true, 100, 0, "+5511999990000", allowed))
    }

    @Test fun readsHistoryNewestFirstSkippingBrokenLines() {
        val lines = listOf("1\t111", "incompleta", "ontem\t222", "2\t")
        assertEquals(listOf(2L to "", 1L to "111"), parseHistory(lines))
    }

    @Test fun offersOnlyNewerVersions() {
        assertTrue(isNewer("1.0.10", "1.0.9"))
        assertTrue(isNewer("1.1", "1.0.9"))
        assertFalse(isNewer("1.0.1", "1.0.1"))
        assertFalse(isNewer("1.0.1", "1.0.2"))
        assertFalse(isNewer("", "1.0.1"))
        assertFalse(isNewer("2.0-beta", "1.0.1"))
    }
}
