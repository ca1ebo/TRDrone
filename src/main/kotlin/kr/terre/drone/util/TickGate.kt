package kr.terre.drone.util

import java.util.UUID

class TickGate {
    private val previous = mutableMapOf<UUID, Int>()
    fun accept(id: UUID, tick: Int, cooldown: Int): Boolean {
        val old = previous[id]
        if (old != null) {
            val elapsed = (tick - old).toUInt().toLong()
            if (elapsed < maxOf(1, cooldown)) return false
        }
        previous[id] = tick
        return true
    }
    fun remove(id: UUID) { previous.remove(id) }
}
