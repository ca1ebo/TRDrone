package kr.terre.drone.service

import kr.hqservice.framework.global.core.component.Service
import me.neznamy.tab.api.TabAPI
import me.neznamy.tab.api.TabPlayer
import me.neznamy.tab.api.nametag.NameTagManager
import java.util.UUID

@Service
class TabNameTagService {
    private data class Lease(var manager: NameTagManager, var player: TabPlayer, var originallyHidden: Boolean)
    private val leases = mutableMapOf<UUID, Lease>()

    fun hide(id: UUID) {
        val api = TabAPI.getInstance()
        val manager = checkNotNull(api.nameTagManager) { "TAB의 scoreboard-teams 기능을 활성화해 주세요." }
        val player = checkNotNull(api.getPlayer(id)) { "TAB 플레이어가 아직 준비되지 않았습니다." }
        val lease = leases[id]
        if (lease == null) {
            leases[id] = Lease(manager, player, manager.hasHiddenNameTag(player))
        } else if (lease.manager !== manager || lease.player !== player) {
            // TAB reload 후 새 manager/player에 적용하고 원래 숨김 상태도 보존합니다.
            lease.originallyHidden = lease.originallyHidden || manager.hasHiddenNameTag(player)
            lease.manager = manager
            lease.player = player
        }
        if (!manager.hasHiddenNameTag(player)) manager.hideNameTag(player)
    }

    fun restore(id: UUID) {
        val lease = leases.remove(id) ?: return
        val api = TabAPI.getInstance()
        val manager = api.nameTagManager ?: return
        val player = api.getPlayer(id) ?: return
        if (lease.originallyHidden) manager.hideNameTag(player)
        else if (manager === lease.manager && player === lease.player) manager.showNameTag(player)
        // reload 직후 재적용 전 해제된 경우, 새 manager의 자체 상태를 덮어쓰지 않습니다.
    }
}
