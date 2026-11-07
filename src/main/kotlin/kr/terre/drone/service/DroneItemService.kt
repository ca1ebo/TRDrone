package kr.terre.drone.service

import dev.lone.itemsadder.api.CustomStack
import kr.hqservice.framework.global.core.component.Service
import kr.terre.drone.data.DroneItem
import kr.terre.drone.registry.DroneRegistry
import org.bukkit.inventory.ItemStack

@Service
class DroneItemService(private val registry: DroneRegistry) {
    fun identify(stack: ItemStack): DroneItem? {
        if (stack.type.isAir || stack.amount <= 0) return null
        val custom = CustomStack.byItemStack(stack) ?: return null
        val id = custom.namespacedID
        val registered = CustomStack.getInstance(id) ?: return null
        if (registered.modelPath.isNullOrBlank()) return null
        val current = registered.itemStack
        val meta = stack.itemMeta ?: return null
        val currentMeta = current.itemMeta ?: return null
        if (!meta.hasCustomModelData() || !currentMeta.hasCustomModelData()) return null
        if (stack.type != current.type || meta.customModelData != currentMeta.customModelData) return null
        return DroneItem(id, stack)
    }

    fun matches(stack: ItemStack): Boolean {
        val item = registry.item ?: return false
        if (!item.matches(stack)) return false
        return CustomStack.byItemStack(stack)?.namespacedID == item.namespacedId
    }

    fun isCurrent(item: DroneItem): Boolean = identify(item.copy())?.namespacedId == item.namespacedId
}
