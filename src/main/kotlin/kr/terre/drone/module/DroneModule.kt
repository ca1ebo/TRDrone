package kr.terre.drone.module

import kr.hqservice.framework.bukkit.core.component.module.Module
import kr.hqservice.framework.bukkit.core.component.module.Setup
import kr.hqservice.framework.bukkit.core.component.module.Teardown
import kr.terre.drone.config.SettingConfig
import kr.terre.drone.registry.DroneRegistry
import kr.terre.drone.registry.SettingRegistry
import kr.terre.drone.service.DroneService
import kr.terre.drone.storage.DroneItemStorage

@Module
class DroneModule(
    private val config: SettingConfig,
    private val settings: SettingRegistry,
    private val storage: DroneItemStorage,
    private val registry: DroneRegistry,
    private val drones: DroneService
) {
    @Setup
    fun setup() {
        settings.restore(config.read())
        registry.item = storage.read()
        try { drones.start() }
        catch (failure: Exception) { drones.close(); throw failure }
        catch (failure: LinkageError) { drones.close(); throw failure }
    }

    @Teardown
    fun teardown() { drones.close() }
}
