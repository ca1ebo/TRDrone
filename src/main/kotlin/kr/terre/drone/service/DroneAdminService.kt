package kr.terre.drone.service

import kr.hqservice.framework.global.core.component.Service
import kr.terre.drone.config.SettingConfig
import kr.terre.drone.registry.DroneRegistry
import kr.terre.drone.registry.SettingRegistry
import kr.terre.drone.storage.DroneItemStorage
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.util.logging.Level

@Service
class DroneAdminService(
    private val plugin: Plugin,
    private val registry: DroneRegistry,
    private val settings: SettingRegistry,
    private val config: SettingConfig,
    private val storage: DroneItemStorage,
    private val items: DroneItemService,
    private val drones: DroneService
) {
    fun apply(player: Player) {
        val held = player.inventory.itemInMainHand.clone()
        if (held.type.isAir) { settings.send(player, "hold-item"); return }
        execute(player, "save-failed") {
            val item = items.identify(held) ?: run { settings.send(player, "invalid-item"); return@execute }
            storage.save(item)
            drones.stopAll(true)
            registry.item = item
            settings.send(player, "item-applied")
        }
    }

    fun give(sender: CommandSender, target: Player, amount: Int) {
        if (amount !in 1..2304) { settings.send(sender, "invalid-amount"); return }
        execute(sender, "failed") {
            val registered = registry.item ?: run { settings.send(sender, "item-not-set"); return@execute }
            if (!items.isCurrent(registered)) { settings.send(sender, "stale-item"); return@execute }
            val prototype = registered.copy()
            val inventory = target.inventory
            val max = minOf(prototype.maxStackSize, inventory.maxStackSize)
            val space = inventory.storageContents.sumOf {
                when {
                    it == null || it.type.isAir -> max
                    prototype.isSimilar(it) -> (max - it.amount).coerceAtLeast(0)
                    else -> 0
                }
            }
            if (space < amount) { settings.send(sender, "inventory-full"); return@execute }
            var remaining = amount
            while (remaining > 0) {
                val count = minOf(remaining, max)
                val stack = prototype.clone().apply { this.amount = count }
                check(inventory.addItem(stack).isEmpty()) { "Inventory changed during give" }
                remaining -= count
            }
            settings.send(sender, "given", "%player%" to target.name, "%amount%" to amount.toString())
        }
    }

    fun reload(sender: CommandSender) {
        execute(sender, "reload-failed") {
            val nextSetting = config.read()
            val nextItem = storage.read()
            drones.stopAll(true)
            registry.item = nextItem
            settings.restore(nextSetting)
            settings.send(sender, "reload-success")
        }
    }

    private fun execute(sender: CommandSender, error: String, action: () -> Unit) {
        try { action() }
        catch (failure: Exception) {
            plugin.logger.log(Level.SEVERE, "드론 관리자 처리 실패", failure)
            settings.send(sender, error)
        } catch (failure: LinkageError) {
            plugin.logger.log(Level.SEVERE, "드론 API 호환성 오류", failure)
            settings.send(sender, "failed")
        }
    }
}
