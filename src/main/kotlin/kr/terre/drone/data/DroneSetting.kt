package kr.terre.drone.data

data class DroneSetting(
    val enabled: Boolean = true,
    val cooldownTicks: Int = 10,
    val hideBody: Boolean = true,
    val hideArmor: Boolean = true,
    val showHeldItem: Boolean = true,
    val yOffset: Double = 0.85,
    val scale: Float = 0.45f,
    val yawOffset: Float = 0f,
    val hideFromOwner: Boolean = true,
    val hideNameTag: Boolean = true,
    val worlds: Set<String> = emptySet(),
    val messages: Map<String, String> = emptyMap()
) {
    fun allows(world: String) = worlds.isEmpty() || world in worlds
}
