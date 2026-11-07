package kr.terre.drone.storage

import kr.hqservice.framework.global.core.component.Bean
import kr.terre.drone.data.DroneItem
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.Plugin
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

@Bean
class DroneItemStorage(private val plugin: Plugin) {
    private val file get() = File(plugin.dataFolder, "drone-item.yml")

    fun read(): DroneItem? {
        if (!file.exists()) return null
        val yaml = YamlConfiguration().apply { load(file) }
        require(yaml.getInt("version") == 1) { "Unsupported drone-item.yml version" }
        val id = requireNotNull(yaml.getString("namespaced-id"))
        require(id.matches(Regex("[a-z0-9_.-]+:[a-z0-9_/.-]+"))) { "Invalid ItemsAdder ID" }
        val encoded = requireNotNull(yaml.getString("item-data"))
        val item = ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded))
        require(!item.type.isAir && item.amount > 0) { "Empty drone item" }
        return DroneItem(id, item)
    }

    fun save(item: DroneItem) {
        Files.createDirectories(plugin.dataFolder.toPath())
        val yaml = YamlConfiguration().apply {
            set("version", 1)
            set("namespaced-id", item.namespacedId)
            set("item-data", Base64.getEncoder().encodeToString(item.copy().serializeAsBytes()))
        }
        val temporary = Files.createTempFile(plugin.dataFolder.toPath(), "drone-item-", ".tmp")
        try {
            FileOutputStream(temporary.toFile()).use {
                it.write(yaml.saveToString().toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            try {
                Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
