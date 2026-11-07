package kr.terre.drone.service

import com.comphenix.protocol.PacketType
import com.comphenix.protocol.ProtocolLibrary
import com.comphenix.protocol.events.ListenerPriority
import com.comphenix.protocol.events.PacketAdapter
import com.comphenix.protocol.events.PacketEvent
import com.comphenix.protocol.wrappers.EnumWrappers.ItemSlot
import com.comphenix.protocol.wrappers.Pair as SlotPair
import com.comphenix.protocol.wrappers.WrappedDataValue
import com.comphenix.protocol.wrappers.WrappedDataWatcher
import kr.hqservice.framework.global.core.component.Service
import kr.terre.drone.registry.DroneRegistry
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.util.logging.Level

@Service
class AppearanceService(private val plugin: Plugin, private val registry: DroneRegistry) {
    private val protocol get() = ProtocolLibrary.getProtocolManager()
    private var listener: PacketAdapter? = null

    fun start() {
        check(listener == null)
        listener = object : PacketAdapter(plugin, ListenerPriority.HIGHEST,
            PacketType.Play.Server.ENTITY_METADATA, PacketType.Play.Server.ENTITY_EQUIPMENT) {
            override fun onPacketSending(event: PacketEvent) {
                if (event.isCancelled) return
                val session = registry.packetSessions[event.packet.integers.readSafely(0)] ?: return
                // 본인에게 보내는 패킷은 그대로 둡니다. F5에서는 실제 스킨과 장비가 보여야 합니다.
                if (event.player.uniqueId == session.ownerId) return
                try {
                    val setting = session.setting
                    if (event.packetType == PacketType.Play.Server.ENTITY_METADATA && setting.hideBody) {
                        val values = event.packet.dataValueCollectionModifier.read(0)
                        if (values.none { it.index == 0 }) return
                        val copy = event.packet.shallowClone()
                        copy.dataValueCollectionModifier.write(0, values.map {
                            if (it.index == 0) WrappedDataValue(0, it.serializer, invisible(it.value as Byte)) else it
                        })
                        event.packet = copy
                    } else if (event.packetType == PacketType.Play.Server.ENTITY_EQUIPMENT) {
                        val pairs = event.packet.slotStackPairLists.read(0)
                        val copy = event.packet.shallowClone()
                        copy.slotStackPairLists.write(0, pairs.map { hideEquipment(it, setting.hideArmor, setting.showHeldItem) })
                        event.packet = copy
                    }
                } catch (failure: Exception) {
                    if (registry.packetFailures.add(session.ownerId)) {
                        plugin.logger.log(Level.SEVERE, "드론 외형 패킷 처리 실패: ${session.ownerId}", failure)
                    }
                }
            }
        }.also(protocol::addPacketListener)
    }

    // 본인에는 실제 상태, 다른 관찰자에게는 드론 상태를 직접 보냅니다.
    fun refresh(player: Player) {
        val viewers = protocol.getEntityTrackers(player).toMutableSet().apply { add(player) }
        var failure: Exception? = null
        viewers.filter { it.isOnline && (it == player || it.canSee(player)) }.forEach { viewer ->
            try { refresh(player, viewer) }
            catch (error: Exception) {
                if (failure == null) failure = error else failure!!.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    fun refresh(player: Player, viewer: Player) {
        if (!viewer.isOnline || (viewer != player && !viewer.canSee(player))) return
        val session = registry.sessions[player.uniqueId]
        val setting = if (viewer != player) session?.setting else null
        val flags = WrappedDataWatcher.getEntityWatcher(player).getByte(0)
        val metadata = protocol.createPacket(PacketType.Play.Server.ENTITY_METADATA).apply {
            integers.write(0, player.entityId)
            dataValueCollectionModifier.write(0, listOf(
                WrappedDataValue(0, WrappedDataWatcher.Registry.get(java.lang.Byte::class.java),
                    if (setting?.hideBody == true) invisible(flags) else flags)
            ))
        }
        val inventory = player.inventory
        val equipment = protocol.createPacket(PacketType.Play.Server.ENTITY_EQUIPMENT).apply {
            integers.write(0, player.entityId)
            val actual = listOf(
                SlotPair(ItemSlot.HEAD, inventory.helmet ?: ItemStack(Material.AIR)),
                SlotPair(ItemSlot.CHEST, inventory.chestplate ?: ItemStack(Material.AIR)),
                SlotPair(ItemSlot.LEGS, inventory.leggings ?: ItemStack(Material.AIR)),
                SlotPair(ItemSlot.FEET, inventory.boots ?: ItemStack(Material.AIR)),
                SlotPair(ItemSlot.MAINHAND, inventory.itemInMainHand),
                SlotPair(ItemSlot.OFFHAND, inventory.itemInOffHand)
            )
            slotStackPairLists.write(0, if (setting == null) actual else actual.map {
                hideEquipment(it, setting.hideArmor, setting.showHeldItem)
            })
        }
        // 이미 수신자별로 구성한 패킷이므로 리스너에서 다시 변형하지 않습니다.
        protocol.sendServerPacket(viewer, metadata, false)
        protocol.sendServerPacket(viewer, equipment, false)
    }

    fun close() {
        listener?.let(protocol::removePacketListener)
        listener = null
    }

    companion object {
        fun invisible(flags: Byte): Byte = (flags.toInt() or 0x20).toByte()

        private fun hideEquipment(pair: SlotPair<ItemSlot, ItemStack>, hideArmor: Boolean, showHeldItem: Boolean): SlotPair<ItemSlot, ItemStack> {
            val hand = pair.first == ItemSlot.MAINHAND || pair.first == ItemSlot.OFFHAND
            return if ((!hand && hideArmor) || (hand && !showHeldItem))
                SlotPair(pair.first, ItemStack(Material.AIR)) else pair
        }
    }
}
