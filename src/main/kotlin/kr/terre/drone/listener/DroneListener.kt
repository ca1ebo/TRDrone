package kr.terre.drone.listener

import dev.lone.itemsadder.api.Events.ItemsAdderLoadDataEvent
import kr.hqservice.framework.bukkit.core.HQBukkitPlugin
import kr.hqservice.framework.bukkit.core.listener.HandleOrder
import kr.hqservice.framework.bukkit.core.listener.Listener
import kr.hqservice.framework.bukkit.core.listener.Subscribe
import kr.terre.drone.registry.SettingRegistry
import kr.terre.drone.service.DroneItemService
import kr.terre.drone.service.DroneService
import kr.terre.drone.util.TickGate
import io.papermc.paper.event.player.PlayerTrackEntityEvent
import io.papermc.paper.event.player.PlayerUntrackEntityEvent
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.event.Event
import org.bukkit.event.block.Action
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerGameModeChangeEvent
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.inventory.EquipmentSlot
import java.util.logging.Level

@Listener
class DroneListener(
    private val plugin: HQBukkitPlugin,
    private val settings: SettingRegistry,
    private val items: DroneItemService,
    private val drones: DroneService
) {
    private val gate = TickGate()

    @Subscribe(HandleOrder.LAST, false)
    fun onInteract(event: PlayerInteractEvent) {
        if (event.action != Action.RIGHT_CLICK_AIR && event.action != Action.RIGHT_CLICK_BLOCK) return
        if (!drones.ready) return
        val player = event.player
        try {
            if (!items.matches(player.inventory.itemInMainHand)) return
            if (event.hand == EquipmentSlot.OFF_HAND) {
                deny(event) // 같은 클릭의 보조 손 이벤트만 차단
                return
            }
            if (event.hand != EquipmentSlot.HAND || event.useItemInHand() == Event.Result.DENY) return
            deny(event)
            if (!gate.accept(player.uniqueId, Bukkit.getCurrentTick(), settings.setting.cooldownTicks)) return
            drones.toggle(player)
        } catch (failure: Exception) {
            plugin.logger.log(Level.SEVERE, "드론 아이템 우클릭 처리 실패", failure)
            settings.send(player, "failed")
        } catch (failure: LinkageError) {
            plugin.logger.log(Level.SEVERE, "ItemsAdder API 호환성 오류", failure)
            settings.send(player, "failed")
        }
    }

    @Subscribe
    fun onQuit(event: PlayerQuitEvent) {
        gate.remove(event.player.uniqueId)
        drones.forgetViewer(event.player.uniqueId)
        drones.stop(event.player.uniqueId)
    }

    @Subscribe
    fun onJoin(event: PlayerJoinEvent) {
        plugin.getScheduler().runTask { drones.syncViewer(event.player) }
    }

    @Subscribe
    fun onWorldChange(event: PlayerChangedWorldEvent) {
        plugin.getScheduler().runTask { drones.syncViewer(event.player) }
    }

    @Subscribe(HandleOrder.MONITOR, true)
    fun onTrack(event: PlayerTrackEntityEvent) {
        val owner = event.entity as? org.bukkit.entity.Player ?: return
        plugin.getScheduler().runTask { drones.syncTracked(owner, event.player) }
    }

    @Subscribe(HandleOrder.MONITOR, true)
    fun onUntrack(event: PlayerUntrackEntityEvent) {
        val owner = event.entity as? org.bukkit.entity.Player ?: return
        drones.forgetTracked(owner.uniqueId, event.player.uniqueId)
    }

    @Subscribe
    fun onDeath(event: PlayerDeathEvent) { drones.stop(event.entity.uniqueId) }

    @Subscribe(HandleOrder.MONITOR, true)
    fun onGameMode(event: PlayerGameModeChangeEvent) {
        if (event.newGameMode == GameMode.SPECTATOR) drones.stop(event.player.uniqueId, true)
    }

    @Subscribe
    @Suppress("UNUSED_PARAMETER")
    fun onItemsAdderReload(event: ItemsAdderLoadDataEvent) {
        // 이벤트가 비동기로 호출될 수 있으므로 메인 스레드로 넘깁니다.
        if (plugin.isEnabled) plugin.getScheduler().runTask {
            if (drones.ready) drones.stopAll(true)
        }
    }

    @Subscribe
    fun onEntitiesLoad(event: EntitiesLoadEvent) { drones.removeOrphans(event.entities) }

    private fun deny(event: PlayerInteractEvent) {
        event.setUseInteractedBlock(Event.Result.DENY)
        event.setUseItemInHand(Event.Result.DENY)
    }
}
