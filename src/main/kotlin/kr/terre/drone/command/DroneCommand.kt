package kr.terre.drone.command

import kr.hqservice.framework.command.ArgumentLabel
import kr.hqservice.framework.command.Command
import kr.hqservice.framework.command.CommandExecutor
import kr.terre.drone.registry.SettingRegistry
import kr.terre.drone.service.DroneAdminService
import kr.terre.drone.service.DroneService
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

@Command(label = "드론", aliases = ["drone"])
class DroneCommand(
    private val admin: DroneAdminService,
    private val drones: DroneService,
    private val settings: SettingRegistry
) {
    @CommandExecutor("적용", "손에 든 ItemsAdder 아이템을 드론으로 등록합니다.", permission = "trdrone.admin", priority = 1)
    fun apply(player: Player) { admin.apply(player) }

    @CommandExecutor("지급", "등록된 드론 아이템을 지급합니다.", permission = "trdrone.admin", priority = 2)
    fun give(sender: CommandSender, @ArgumentLabel("유저") target: Player, @ArgumentLabel("수량") amount: Int?) {
        admin.give(sender, target, amount ?: 1)
    }

    @CommandExecutor("해제", "드론 변신을 해제합니다.", priority = 3)
    fun release(player: Player) {
        // 변신 후 권한을 잃어도 본인의 변신은 해제할 수 있습니다.
        if (!drones.stop(player.uniqueId, true)) settings.send(player, "not-transformed")
    }

    @CommandExecutor("강제해제", "대상의 드론 변신을 해제합니다.", permission = "trdrone.admin", priority = 4)
    fun forceRelease(sender: CommandSender, @ArgumentLabel("유저") target: Player) {
        if (drones.stop(target.uniqueId, true)) {
            settings.send(sender, "force-untransform", "%player%" to target.name)
        } else settings.send(sender, "not-transformed")
    }

    @CommandExecutor("리로드", "config.yml을 리로드합니다.", permission = "trdrone.admin", priority = 5)
    fun reload(sender: CommandSender) { admin.reload(sender) }
}
