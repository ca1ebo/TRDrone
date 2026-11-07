package kr.terre.drone.service

import com.comphenix.protocol.PacketType
import com.comphenix.protocol.ProtocolLibrary
import com.comphenix.protocol.events.ListenerPriority
import com.comphenix.protocol.events.PacketAdapter
import com.comphenix.protocol.events.PacketEvent
import kr.hqservice.framework.bukkit.core.HQBukkitPlugin
import kr.hqservice.framework.global.core.component.Service
import org.bukkit.Bukkit
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import java.lang.reflect.Method
import java.util.UUID
import java.util.logging.Level

/** MagicCosmetics의 가상 치장은 관찰자별로 숨기고, 다시 전송되는 생성 패킷도 차단합니다. */
@Service
class MagicCosmeticsVisibility(private val plugin: HQBukkitPlugin) {
    private data class Hidden(val cosmetic: Any, val target: Any, val entityId: Int?, val restore: (Player) -> Unit)
    private val hidden = mutableMapOf<UUID, MutableMap<UUID, MutableSet<Hidden>>>()
    private val warned = mutableSetOf<String>()
    @Volatile private var blockedSpawns: Map<Int, Set<UUID>> = emptyMap()
    private var listener: PacketAdapter? = null

    fun start() {
        check(listener == null)
        listener = object : PacketAdapter(plugin, ListenerPriority.HIGHEST,
            PacketType.Play.Server.SPAWN_ENTITY, PacketType.Play.Server.SPAWN_ENTITY_LIVING) {
            override fun onPacketSending(event: PacketEvent) {
                if (event.isCancelled) return
                val entityId = event.packet.integers.readSafely(0) ?: return
                if (event.player.uniqueId in blockedSpawns[entityId].orEmpty()) event.isCancelled = true
            }
        }.also { ProtocolLibrary.getProtocolManager().addPacketListener(it) }
    }

    fun close() {
        listener?.let { ProtocolLibrary.getProtocolManager().removePacketListener(it) }
        listener = null
        hidden.clear()
        blockedSpawns = emptyMap()
    }

    fun hide(owner: Player, viewer: Player) {
        if (owner == viewer || !viewer.isOnline || owner.world != viewer.world) return
        val cosmetics = inUse(owner) ?: return
        val marked = hidden.getOrPut(owner.uniqueId) { mutableMapOf() }
            .getOrPut(viewer.uniqueId) { mutableSetOf() }
        cosmetics.forEach { cosmetic ->
            try {
                val target = displayTarget(cosmetic) ?: return@forEach
                val entityId = if (target is Entity) null else fakeEntityId(target)
                val previous = marked.firstOrNull { it.cosmetic === cosmetic && it.target === target && it.entityId == entityId }
                if (previous != null) {
                    // MagicCosmetics가 주기적으로 가상 엔티티를 재등록할 수 있습니다.
                    if (target !is Entity && viewer.uniqueId in viewers(target)) {
                        method(target.javaClass, "remove")?.invoke(target, viewer)
                    }
                    return@forEach
                }
                marked.removeIf { it.cosmetic === cosmetic }
                val removed = when (target) {
                    is Entity -> {
                        if (target is Player) return@forEach
                        viewer.hideEntity(plugin, target)
                        Hidden(cosmetic, target, null) { it.showEntity(plugin, target) }
                    }
                    else -> {
                        val remove = method(target.javaClass, "remove") ?: return@forEach
                        val spawn = method(target.javaClass, "spawn") ?: return@forEach
                        remove.invoke(target, viewer)
                        Hidden(cosmetic, target, entityId) {
                            // 생성 패킷을 차단한 뒤 라이브러리의 관찰자 목록에 남았을 수도 있습니다.
                            remove.invoke(target, it)
                            spawn.invoke(target, it)
                        }
                    }
                }
                marked.add(removed)
            } catch (failure: Exception) {
                warn(cosmetic.javaClass.name, "관찰자별 치장 숨김 실패", failure)
            } catch (failure: LinkageError) {
                warn(cosmetic.javaClass.name, "관찰자별 치장 API 호환성 오류", failure)
            }
        }
        marked.retainAll { it.cosmetic in cosmetics && runCatching { displayTarget(it.cosmetic) === it.target }.getOrDefault(false) }
        updateBlockedSpawns()
    }

    fun forgetViewer(viewerId: UUID) {
        hidden.values.forEach { it.remove(viewerId) }
        updateBlockedSpawns()
    }

    fun forget(ownerId: UUID, viewerId: UUID) {
        hidden[ownerId]?.remove(viewerId)
        updateBlockedSpawns()
    }

    fun forgetOwner(ownerId: UUID) {
        hidden.remove(ownerId)
        updateBlockedSpawns()
    }

    fun restore(ownerId: UUID) {
        val viewers = hidden.remove(ownerId) ?: return
        updateBlockedSpawns()
        val owner = Bukkit.getPlayer(ownerId) ?: return
        val active = inUse(owner)?.toSet() ?: return
        viewers.forEach { (viewerId, entries) ->
            val viewer = Bukkit.getPlayer(viewerId) ?: return@forEach
            if (!viewer.isOnline || viewer.world != owner.world || !viewer.canSee(owner)) return@forEach
            entries.filter { it.cosmetic in active && runCatching { displayTarget(it.cosmetic) === it.target }.getOrDefault(false) }.forEach { entry ->
                try { entry.restore(viewer) }
                catch (failure: Exception) { warn(entry.cosmetic.javaClass.name, "관찰자별 치장 복원 실패", failure) }
                catch (failure: LinkageError) { warn(entry.cosmetic.javaClass.name, "치장 복원 API 호환성 오류", failure) }
            }
        }
    }

    private fun displayTarget(cosmetic: Any): Any? {
        return when (cosmetic.javaClass.name) {
            "com.francobm.magicosmetics.cache.cosmetics.backpacks.Bag" ->
                optionalNoArg(cosmetic, "getBag") ?: modelEntity(cosmetic, "getBackPackEngine", "getBackPackUniqueId")
            "com.francobm.magicosmetics.cache.cosmetics.balloons.Balloon" -> {
                val ia = optionalNoArg(cosmetic, "getBalloonIA")
                optionalField(cosmetic, "playerBalloon")
                    ?: modelEntity(cosmetic, "getBalloonEngine", "getBalloonUniqueId")
                    ?: ia?.let { optionalNoArg(it, "getCustomEntity") }?.let { optionalNoArg(it, "getEntity") as? Entity }
            }
            // Hat과 WStick은 플레이어 장비로 렌더링되므로 AppearanceService가 숨깁니다.
            else -> null
        }
    }

    private fun modelEntity(cosmetic: Any, getter: String, uuidGetter: String): Entity? {
        val model = optionalNoArg(cosmetic, getter) ?: return null
        val id = optionalNoArg(model, uuidGetter) as? UUID ?: return null
        // 일부 백팩 엔진은 모델 ID 대신 주인 플레이어의 UUID를 돌려줍니다.
        return Bukkit.getEntity(id)?.takeUnless { it is Player }
    }

    private fun optionalField(instance: Any, name: String): Any? =
        instance.javaClass.declaredFields.firstOrNull { it.name == name }?.apply { isAccessible = true }?.get(instance)

    private fun optionalNoArg(instance: Any, name: String): Any? =
        instance.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 }?.invoke(instance)

    private fun fakeEntityId(target: Any): Int? {
        val entity = optionalNoArg(target, "getEntity") ?: return null
        if (entity is Entity) return entity.entityId
        return (optionalNoArg(entity, "getId") ?: optionalNoArg(entity, "getEntityId")) as? Int
    }

    private fun viewers(target: Any): Collection<UUID> =
        (optionalNoArg(target, "getViewers") as? Iterable<*>)?.filterIsInstance<UUID>().orEmpty()

    private fun method(type: Class<*>, name: String): Method? =
        type.methods.firstOrNull { it.name == name && it.parameterTypes.contentEquals(arrayOf(Player::class.java)) }

    private fun updateBlockedSpawns() {
        blockedSpawns = hidden.values
            .flatMap { byViewer -> byViewer.flatMap { (viewerId, entries) ->
                entries.mapNotNull { entry -> entry.entityId?.let { it to viewerId } }
            } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, viewers) -> viewers.toSet() }
    }

    private fun inUse(owner: Player): List<Any>? {
        return try {
            val plugin = Bukkit.getPluginManager().getPlugin("MagicCosmetics")
                ?.takeIf { it.isEnabled } ?: return null
            val type = plugin.javaClass.classLoader.loadClass("com.francobm.magicosmetics.cache.PlayerData")
            val data = type.getMethod("getPlayer", OfflinePlayer::class.java).invoke(null, owner) ?: return null
            (type.getMethod("cosmeticsInUse").invoke(data) as? Iterable<*>)?.filterNotNull()
        } catch (failure: Exception) {
            warn("PlayerData", "착용 치장 조회 실패", failure)
            null
        } catch (failure: LinkageError) {
            warn("PlayerData", "착용 치장 API 호환성 오류", failure)
            null
        }
    }

    private fun warn(type: String, message: String, failure: Throwable) {
        if (warned.add("$type:$message")) plugin.logger.log(Level.WARNING, "MagicCosmetics $type: $message", failure)
    }
}
