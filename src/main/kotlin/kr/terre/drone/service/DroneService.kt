package kr.terre.drone.service

import kr.hqservice.framework.bukkit.core.HQBukkitPlugin
import kr.hqservice.framework.bukkit.core.scheduler.HQTask
import kr.hqservice.framework.global.core.component.Service
import kr.terre.drone.registry.DroneRegistry
import kr.terre.drone.registry.DroneSession
import kr.terre.drone.registry.SettingRegistry
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.entity.Entity
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Player
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import java.util.logging.Level

@Service
class DroneService(
    private val plugin: HQBukkitPlugin,
    private val registry: DroneRegistry,
    private val settings: SettingRegistry,
    private val items: DroneItemService,
    private val appearance: AppearanceService,
    private val tab: TabNameTagService,
    private val cosmetics: MagicCosmeticsVisibility
) {
    private val marker = NamespacedKey(plugin, "drone-display")
    private var ticker: HQTask? = null
    private var tick = 0L
    var ready = false
        private set

    fun start() {
        Bukkit.getWorlds().forEach { world -> removeOrphans(world.entities) }
        appearance.start()
        cosmetics.start()
        ticker = plugin.getScheduler().runTaskTimer(1, 1) { update() }
        ready = true
    }

    fun toggle(player: Player) {
        if (registry.sessions.containsKey(player.uniqueId)) {
            stop(player.uniqueId, true)
            return
        }
        val setting = settings.setting
        val rejection = when {
            !ready -> "unavailable"
            !player.hasPermission("trdrone.use") -> "no-permission"
            !setting.enabled -> "disabled"
            !setting.allows(player.world.name) -> "not-allowed-world"
            player.gameMode == GameMode.SPECTATOR -> "spectator"
            player.isDead -> "unavailable"
            else -> null
        }
        if (rejection != null) { settings.send(player, rejection); return }
        val item = registry.item ?: run { settings.send(player, "item-not-set"); return }
        try {
            if (!items.isCurrent(item)) { settings.send(player, "stale-item"); return }
            val session = DroneSession(player.uniqueId, player.entityId, item, setting)
            registry.add(session)
            if (setting.hideNameTag) tab.hide(player.uniqueId)
            session.display = spawn(player, session)
            appearance.refresh(player)
            settings.send(player, "transform")
        } catch (failure: Exception) {
            stop(player.uniqueId)
            plugin.logger.log(Level.SEVERE, "드론 변신 실패: ${player.uniqueId}", failure)
            settings.send(player, "failed")
        } catch (failure: LinkageError) {
            stop(player.uniqueId)
            plugin.logger.log(Level.SEVERE, "드론 API 호환성 오류", failure)
            settings.send(player, "failed")
        }
    }

    fun stop(id: UUID, notify: Boolean = false): Boolean {
        val session = registry.remove(id) ?: return false
        cleanup("드론 표시 제거", id) { session.display?.remove() }
        cleanup("MagicCosmetics 치장 복원", id) { cosmetics.restore(id) }
        cleanup("TAB 네임태그 복원", id) { tab.restore(id) }
        val player = Bukkit.getPlayer(id)
        if (player != null && player.isOnline) {
            cleanup("플레이어 외형 복원", id) { appearance.refresh(player) }
            if (notify) settings.send(player, "untransform")
        }
        return true
    }

    fun stopAll(notify: Boolean = false) {
        registry.sessions.keys.toList().forEach { stop(it, notify) }
    }

    fun close() {
        ready = false
        ticker?.cancel()
        ticker = null
        stopAll()
        cosmetics.close()
        appearance.close()
    }

    private fun update() {
        tick++
        registry.sessions.values.toList().forEach { session ->
            val player = Bukkit.getPlayer(session.ownerId)
            if (player == null || !player.isOnline || player.isDead || player.gameMode == GameMode.SPECTATOR ||
                !settings.setting.allows(player.world.name) || !settings.setting.enabled ||
                session.ownerId in registry.packetFailures) {
                stop(session.ownerId, player?.isOnline == true)
                return@forEach
            }
            try {
                var display = session.display ?: error("Missing drone display")
                if (display.world != player.world) {
                    display.remove()
                    cosmetics.forgetOwner(session.ownerId)
                    display = spawn(player, session).also { session.display = it }
                    appearance.refresh(player)
                }
                check(display.isValid) { "Drone display removed or unloaded" }
                val target = location(player, session)
                if (session.lastTarget != target) {
                    // 1.20.1에는 Display#setTeleportDuration이 없습니다. 위치도 transformation으로 보간합니다.
                    if (display.location.distanceSquared(target) > 64.0) {
                        // 기존 앵커를 이동하면 이전 translation이 새 좌표에 잠시 적용되어 드론이 앞으로 튑니다.
                        // 새 위치에 완성된 표시를 먼저 준비한 다음 기존 표시를 제거합니다.
                        val previous = display
                        display = spawn(player, session)
                        session.display = display
                        previous.remove()
                    } else {
                        display.transformation = transform(target, display.location, session)
                        display.interpolationDelay = 0
                        session.lastTarget = target.clone()
                    }
                }
                if (tick % 10 == 0L) {
                    if (session.setting.hideNameTag) tab.hide(session.ownerId)
                    syncVisibility(player, display)
                }
            } catch (failure: Exception) {
                plugin.logger.log(Level.WARNING, "드론 동기화 실패: ${session.ownerId}", failure)
                stop(session.ownerId, true)
            } catch (failure: LinkageError) {
                plugin.logger.log(Level.SEVERE, "드론 API 동기화 오류", failure)
                stop(session.ownerId, true)
            }
        }
    }

    private fun location(player: Player, session: DroneSession): Location = player.location.apply {
        y += session.setting.yOffset
        yaw += session.setting.yawOffset
    }

    private fun anchor(location: Location): Location = location.clone().apply { yaw = 0f; pitch = 0f }

    private fun transform(target: Location, origin: Location, session: DroneSession): Transformation {
        val rotation = Quaternionf().rotationYXZ(
            Math.toRadians(-target.yaw.toDouble()).toFloat(),
            Math.toRadians(target.pitch.toDouble()).toFloat(), 0f
        )
        return Transformation(
            Vector3f((target.x - origin.x).toFloat(), (target.y - origin.y).toFloat(), (target.z - origin.z).toFloat()),
            rotation, Vector3f(session.setting.scale), Quaternionf()
        )
    }

    private fun spawn(player: Player, session: DroneSession): ItemDisplay {
        var created: ItemDisplay? = null
        try {
            val target = location(player, session)
            val display = player.world.spawn(anchor(target), ItemDisplay::class.java) {
                created = it
                it.isPersistent = false
                it.isVisibleByDefault = false
                it.isInvulnerable = true
                it.setGravity(false)
                it.itemDisplayTransform = ItemDisplay.ItemDisplayTransform.NONE
                it.setItemStack(session.item.copy())
                it.transformation = transform(target, it.location, session)
                it.interpolationDelay = 0
                it.interpolationDuration = 2
                it.shadowRadius = 0f
                // translation은 앵커에서 최대 8블록 이동하므로, 보간 중 컬링되지 않도록 여유를 둡니다.
                it.displayWidth = 18f
                it.displayHeight = 18f
                it.persistentDataContainer.set(marker, PersistentDataType.BYTE, 1.toByte())
            }
            session.lastTarget = target.clone()
            syncVisibility(player, display)
            return display
        } catch (failure: Exception) {
            created?.remove()
            throw failure
        } catch (failure: LinkageError) {
            created?.remove()
            throw failure
        }
    }

    private fun syncVisibility(owner: Player, display: ItemDisplay) {
        owner.world.players.forEach { viewer ->
            if ((viewer != owner || !settings.setting.hideFromOwner) && viewer.canSee(owner))
                viewer.showEntity(plugin, display)
            else viewer.hideEntity(plugin, display)
            if (viewer != owner && viewer.canSee(owner)) cosmetics.hide(owner, viewer)
        }
    }

    /** 신규 관찰자나 시야 재진입 시 관찰자별 외형을 즉시 다시 적용합니다. */
    fun syncTracked(owner: Player, viewer: Player) {
        val session = registry.sessions[owner.uniqueId] ?: return
        if (!viewer.isOnline || owner.world != viewer.world || !viewer.canSee(owner)) return
        appearance.refresh(owner, viewer)
        session.display?.takeIf { it.isValid }?.let { display ->
            if (viewer == owner && session.setting.hideFromOwner) viewer.hideEntity(plugin, display)
            else viewer.showEntity(plugin, display)
        }
        if (viewer != owner) {
            cosmetics.forget(owner.uniqueId, viewer.uniqueId)
            cosmetics.hide(owner, viewer)
        }
    }

    fun syncViewer(viewer: Player) {
        cosmetics.forgetViewer(viewer.uniqueId)
        registry.sessions.values.forEach { session ->
            Bukkit.getPlayer(session.ownerId)?.takeIf { it.world == viewer.world }
                ?.let { syncTracked(it, viewer) }
        }
    }

    fun forgetViewer(viewerId: UUID) { cosmetics.forgetViewer(viewerId) }

    fun forgetTracked(ownerId: UUID, viewerId: UUID) { cosmetics.forget(ownerId, viewerId) }

    fun removeOrphans(entities: Collection<Entity>) {
        val active = registry.sessions.values.mapNotNull { it.display?.uniqueId }.toSet()
        entities.filterIsInstance<ItemDisplay>().filter {
            it.persistentDataContainer.has(marker, PersistentDataType.BYTE) && it.uniqueId !in active
        }.forEach(Entity::remove)
    }

    private fun cleanup(operation: String, id: UUID, action: () -> Unit) {
        try { action() }
        catch (failure: Exception) { plugin.logger.log(Level.WARNING, "$operation 실패: $id", failure) }
        catch (failure: LinkageError) { plugin.logger.log(Level.SEVERE, "$operation API 오류: $id", failure) }
    }
}
