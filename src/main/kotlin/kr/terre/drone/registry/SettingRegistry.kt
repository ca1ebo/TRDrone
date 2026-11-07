package kr.terre.drone.registry

import kr.hqservice.framework.global.core.component.Bean
import kr.terre.drone.data.DroneSetting
import org.bukkit.command.CommandSender

@Bean
class SettingRegistry {
    var setting = DroneSetting()
        private set

    fun restore(value: DroneSetting) { setting = value }

    fun send(sender: CommandSender, key: String, vararg replacements: Pair<String, String>) {
        var message = setting.messages[key] ?: "§c설정된 메시지가 없습니다: $key"
        replacements.forEach { (from, to) -> message = message.replace(from, to) }
        if (message.isNotEmpty()) sender.sendMessage(message)
    }
}
