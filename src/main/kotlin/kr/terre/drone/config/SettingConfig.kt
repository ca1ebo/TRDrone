package kr.terre.drone.config

import kr.hqservice.framework.bukkit.core.extension.colorize
import kr.hqservice.framework.global.core.component.Bean
import kr.hqservice.framework.yaml.config.HQYamlConfiguration
import kr.terre.drone.data.DroneSetting
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.Plugin
import java.io.File

@Bean
class SettingConfig(private val plugin: Plugin, private val config: HQYamlConfiguration) {
    fun read(): DroneSetting {
        // loadConfiguration의 오류 무시 동작을 피하고 잘못된 YAML은 즉시 거부합니다.
        YamlConfiguration().load(File(plugin.dataFolder, "config.yml"))
        config.reload()
        val defaults = plugin.getResource("config.yml")!!.reader(Charsets.UTF_8).use {
            YamlConfiguration.loadConfiguration(it)
        }
        val messages = defaults.getConfigurationSection("messages")!!.getKeys(false).associateWith {
            config.getString("messages.$it", defaults.getString("messages.$it", "")!!).colorize()
        }
        val cooldown = config.getInt("drone-item.cooldown-ticks", 10)
        val legacy = config.getInt("config-version", 1) < 2
        val rawY = config.getDouble("appearance.y-offset", 0.85)
        val rawScale = config.getFloat("appearance.scale", 0.45f)
        // v1의 기본값만 변경합니다. 직접 수정한 값과 원본 파일은 유지합니다.
        val y = if (legacy && rawY == 1.0) 0.85 else rawY
        val scale = if (legacy && rawScale == 1f) 0.45f else rawScale
        if (legacy && (rawY != y || rawScale != scale)) {
            plugin.logger.info("TRDrone config-version 1 기본 크기/높이에 v2 값을 적용했습니다. 파일을 직접 수정하려면 config-version: 2를 설정하세요.")
        }
        val yaw = config.getFloat("appearance.yaw-offset", 0f)
        require(cooldown in 0..1200) { "cooldown-ticks: 0~1200" }
        require(y.isFinite() && y in -5.0..5.0) { "y-offset: -5~5" }
        require(scale.isFinite() && scale in 0.05f..5f) { "scale: 0.05~5" }
        require(yaw.isFinite()) { "yaw-offset must be finite" }
        return DroneSetting(
            config.getBoolean("enabled", true), cooldown,
            config.getBoolean("appearance.hide-player-body", true),
            config.getBoolean("appearance.hide-armor", true),
            config.getBoolean("appearance.show-held-item", true), y, scale, yaw,
            config.getBoolean("appearance.hide-from-owner", true),
            config.getBoolean("tab.enabled", true) && config.getBoolean("tab.hide-nametag-on-transform", true),
            config.getStringList("world-setting").filter(String::isNotBlank).toSet(), messages
        )
    }
}
