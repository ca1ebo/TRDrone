package kr.terre.drone.registry

import kr.hqservice.framework.global.core.component.Bean
import kr.terre.drone.data.DroneItem
import kr.terre.drone.data.DroneSetting
import org.bukkit.entity.ItemDisplay
import org.bukkit.Location
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DroneSession(val ownerId: UUID, val entityId: Int, val item: DroneItem, val setting: DroneSetting) {
    var display: ItemDisplay? = null
    var lastTarget: Location? = null
}

@Bean
class DroneRegistry {
    var item: DroneItem? = null
    val sessions = linkedMapOf<UUID, DroneSession>() // 메인 스레드 전용
    val packetSessions = ConcurrentHashMap<Int, DroneSession>() // 패킷 스레드 조회용
    val packetFailures: MutableSet<UUID> = ConcurrentHashMap.newKeySet()

    fun add(session: DroneSession) {
        sessions[session.ownerId] = session
        packetSessions[session.entityId] = session
    }

    fun remove(id: UUID): DroneSession? = sessions.remove(id)?.also {
        packetSessions.remove(it.entityId)
        packetFailures.remove(id)
    }
}
