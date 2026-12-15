package gp.pro

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.AttackEntityEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.PlayerNetworkMovementTickEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.event.events.WorldChangeEvent
import net.ccbluex.liquidbounce.config.types.list.Tagged
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura
import net.ccbluex.liquidbounce.utils.item.attackDamage
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

/**
 * ArmorBreak：换到"最低伤害武器"出手，利用护甲按伤害扣耐久 → 快速磨穿对手护甲。
 * GpArmorBreakFix 直接调用 internal 方法，不再走反射。
 */
object ModuleArmorBreak : ClientModule("ArmorBreak", GPCategories.ADD_PLUS) {

    // ---- 设置项（与原始 ValueGroup.xxx 的实参逐一对齐）----
    internal val sendEvent by enumChoice("SendEvent", SendEvent.PreAttack)
    internal val clickMode by enumChoice("ClickMode", ClickMode.WindowClick)
    private val minHurtTime by int("MinHurtTime", 3, 0..9)
    private val axe by boolean("AddAxeToArmorBreak", false)
    private val switchBack by boolean("AutoSwitchBackToLowestDamageWeapon", false)
    internal val onGap by boolean("onGap", false)
    private val multiHit by enumChoice("MultiHit", MultiHit.Off)
    private val hitCount by int("HitCount", 2, 2..5)
    private val critPattern by enumChoice("CritPattern", CritPattern.OneCritOneNormal)
    private val critDrop by float("CritDrop", 0.1f, 0.0f..1.0f)
    private val swingEachHit by boolean("SwingEachHit", true)

    // ---- 状态 ----
    private var lastSwordDamage = -1.0
    private var switchEnd = false
    private var lastMultiHitTick = -1

    private fun damageOf(stack: ItemStack): Double = runCatching { stack.attackDamage }.getOrDefault(0.0)

    // ---- 事件入口 ----
    private val attackHandler = handler<AttackEntityEvent> { event ->
        if (sendEvent == SendEvent.PreAttack) {
            (event.entity as? LivingEntity)?.let(::doIt)
        }
    }

    private val packetHandler = handler<PacketEvent> { event ->
        if (sendEvent != SendEvent.Attack || event.origin != TransferOrigin.OUTGOING || event.isCancelled) return@handler
        val p = event.packet
        if (p is ServerboundAttackPacket) {
            (mc.level?.getEntity(p.entityId) as? LivingEntity)?.let(::doIt)
        }
    }

    private val motionHandler = handler<PlayerNetworkMovementTickEvent> { event ->
        val target = ModuleKillAura.targetTracker.target ?: return@handler
        when {
            sendEvent == SendEvent.PostMotion && event.state == EventState.POST -> doIt(target)
            sendEvent == SendEvent.PreMotion && event.state == EventState.PRE -> doIt(target)
        }
    }

    private val worldChangeHandler = handler<WorldChangeEvent> {
        lastSwordDamage = -1.0
        switchEnd = false
        lastMultiHitTick = -1
    }

    internal fun doIt(target: LivingEntity) = GpArmorBreakFix.doIt(target)

    internal fun sendSwitchPacket(slot: Int, player: Player) = GpArmorBreakFix.sendSwitchPacket(slot, player)

    /**
     * 选出"伤害最低"的剑/斧槽位；伤害必须严格高于上一次（lastSwordDamage）才算候选，
     * 一次遍历内耗尽 → switchEnd = true，配合 AutoSwitchBackToLowestDamageWeapon 复位。
     */
    internal fun getSwitchSlot(targetHurtTime: Int): Int {
        if (targetHurtTime <= minHurtTime) {
            lastSwordDamage = -1.0
            switchEnd = false
        }
        if (switchEnd && switchBack) {
            lastSwordDamage = -1.0
        }
        val player: LocalPlayer = mc.player ?: return -1

        val candidates = ArrayList<Pair<Int, Double>>()
        for (slot in 9 until 45) {
            val stack = player.inventoryMenu.getSlot(slot).item
            if (stack.isEmpty) continue
            val item = stack.item
            val isSword = item.builtInRegistryHolder().`is`(ItemTags.SWORDS)
            val isAxe = axe && item.builtInRegistryHolder().`is`(ItemTags.AXES)
            if (!isSword && !isAxe) continue
            val damage = damageOf(stack)
            if (damage > lastSwordDamage) candidates += slot to damage
        }

        val best = candidates.minByOrNull { it.second }
        if (best != null) {
            lastSwordDamage = best.second
            return best.first
        }
        switchEnd = true
        return -1
    }

    /** Gapple 期间的保底换剑（仅剑，不含斧）。 */
    internal fun findBestSword(): Int {
        val player: LocalPlayer = mc.player ?: return -1
        var maxDamage = -1.0
        var bestSlot = -1
        for (slot in 9 until 45) {
            val stack = player.inventoryMenu.getSlot(slot).item
            if (!stack.isEmpty && stack.item.builtInRegistryHolder().`is`(ItemTags.SWORDS)) {
                val damage = damageOf(stack)
                if (damage > maxDamage) {
                    maxDamage = damage
                    bestSlot = slot
                }
            }
        }
        return bestSlot
    }

    /**
     * 多重命中：假下落（Pos 包只改 Y）造暴击 → Attack → 可选 Swing → 逐次切换 crit，
     * 循环结束用 PosRot(onGround) 把客户端"落地状态"还原，避免服务端拉回。
     */
    internal fun sendMultiHit(target: LivingEntity) {
        if (multiHit == MultiHit.Off) return
        if (multiHit == MultiHit.Blocking && !looksBlocking(target)) return
        val player: LocalPlayer = mc.player ?: return
        if (lastMultiHitTick == player.tickCount) return
        lastMultiHitTick = player.tickCount

        val extra = maxOf(hitCount - 1, 1)
        val wasOnGround = player.onGround()
        val wasSneaking = player.isShiftKeyDown

        for (i in 1..extra) {
            try {
                val crit = when (critPattern) {
                    CritPattern.BothCrit -> true
                    CritPattern.BothNormal -> false
                    CritPattern.OneCritOneNormal -> i % 2 == 1
                }
                sendFakeFall(crit)
                if (swingEachHit) sendRaw(ServerboundPunchPacket.INSTANCE)
                sendRaw(ServerboundAttackPacket(target.id))
            } catch (t: Throwable) {
                sendGroundState(wasOnGround, wasSneaking)
            }
        }
        sendGroundState(wasOnGround, wasSneaking)
    }

    private fun sendFakeFall(crit: Boolean) {
        val player: LocalPlayer = mc.player ?: return
        val y = if (crit) player.y - critDrop else player.y
        sendRaw(ServerboundMovePlayerPacket.Pos(player.x, y, player.z, false, false))
    }

    private fun sendGroundState(onGround: Boolean, sneaking: Boolean) {
        val player: LocalPlayer = mc.player ?: return
        if (sneaking) player.isShiftKeyDown = true
        sendRaw(
            ServerboundMovePlayerPacket.PosRot(
                player.x, player.y, player.z, player.yRot, player.xRot, onGround, false
            )
        )
    }

    private fun looksBlocking(target: LivingEntity): Boolean =
        target is Player && target.isBlocking

    private fun sendRaw(packet: Packet<*>) {
        val conn: Connection = mc.connection?.connection ?: return
        runCatching { conn.send(packet, null, true) }
    }

    // ---- 私有枚举 ----
    internal enum class SendEvent(override val tag: String) : Tagged {
        PreAttack("PreAttack"), Attack("Attack"), PostMotion("PostMotion"), PreMotion("PreMotion")
    }

    internal enum class ClickMode(override val tag: String) : Tagged {
        WindowClick("WindowClick"), SendPacket("SendPacket")
    }

    internal enum class MultiHit(override val tag: String) : Tagged {
        Off("Off"), Blocking("Blocking"), Always("Always")
    }

    internal enum class CritPattern(override val tag: String) : Tagged {
        OneCritOneNormal("OneCritOneNormal"), BothCrit("BothCrit"), BothNormal("BothNormal")
    }
}
