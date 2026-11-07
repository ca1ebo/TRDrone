package kr.terre.drone.data

import org.bukkit.inventory.ItemStack

class DroneItem(val namespacedId: String, item: ItemStack) {
    private val prototype = item.clone().apply { amount = 1 }
    fun copy(): ItemStack = prototype.clone()
    fun matches(item: ItemStack): Boolean = prototype.isSimilar(item)
}
