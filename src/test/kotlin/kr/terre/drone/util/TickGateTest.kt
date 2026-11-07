package kr.terre.drone.util

import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TickGateTest {
    private val id = UUID.randomUUID()

    @Test fun sameTickIsBlockedEvenWithZeroCooldown() {
        val gate = TickGate()
        assertTrue(gate.accept(id, 10, 0))
        assertFalse(gate.accept(id, 10, 0))
        assertTrue(gate.accept(id, 11, 0))
    }

    @Test fun rejectedClickDoesNotExtendCooldown() {
        val gate = TickGate()
        assertTrue(gate.accept(id, 100, 10))
        assertFalse(gate.accept(id, 109, 10))
        assertTrue(gate.accept(id, 110, 10))
    }

    @Test fun serverTickOverflowKeepsCooldown() {
        val gate = TickGate()
        assertTrue(gate.accept(id, Int.MAX_VALUE - 1, 4))
        assertFalse(gate.accept(id, Int.MIN_VALUE, 4))
        assertTrue(gate.accept(id, Int.MIN_VALUE + 2, 4))
    }

    @Test fun playersAreIndependentAndQuitClearsCooldown() {
        val gate = TickGate()
        assertTrue(gate.accept(id, 10, 100))
        assertTrue(gate.accept(UUID.randomUUID(), 10, 100))
        gate.remove(id)
        assertTrue(gate.accept(id, 10, 100))
    }
}
