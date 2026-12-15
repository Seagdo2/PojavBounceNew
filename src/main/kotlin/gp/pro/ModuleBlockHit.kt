/*
 * ModuleBlockHit —— 移植自 Vape 4.21 (5AP3) `gg.vape.module.combat.BlockHit`
 *
 * 原理与 Vape 一致: 剑格挡中攻击时，先松开格挡 → 让本次攻击按正常判定结算 →
 * 再按模式要求（立即 / 延迟 / 预判）重新按住格挡。
 *
 * Vape 的四种模式（Manual / Auto / Lag / Predict）在本实现里一一对应；
 * Blink/Lag 相关的网络层逻辑改由「延迟 tick 数」等价表达（移动端同样有效）。
 */
package gp.pro

import net.ccbluex.liquidbounce.config.types.list.Tagged
import net.ccbluex.liquidbounce.event.events.AttackEntityEvent
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.utils.client.interaction
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.item.isSword
import net.minecraft.world.InteractionHand
import kotlin.random.Random

object ModuleBlockHit : ClientModule(
    "BlockHit",
    GPCategories.ADD_PLUS,
    aliases = listOf("AutoBlockHit", "BH"),
) {

    private enum class Mode(override val tag: String) : Tagged {
        /** 只在玩家自己按着右键时补格挡 */
        MANUAL("Manual"),

        /** 攻击后立刻按设定的延迟重新格挡 */
        AUTO("Auto"),

        /** 延迟更久（模拟 lag / blink 后的补格挡） */
        LAG("Lag"),

        /** 0 tick 立刻补格挡，抢在服务端处理攻击之前 */
        PREDICT("Predict"),
    }

    private val mode by enumChoice("Mode", Mode.AUTO)
    private val reBlockDelay by int("Re-Block Delay", 1, 0..5)
    private val chance by int("Chance", 100, 0..100)
    private val onlySword by boolean("Only Sword", true)
    /** 目标角度门限 (度)，对齐 Vape 的 Target angle */
    private val targetAngle by float("Target Angle", 90f, 0f..180f)
    /** 目标距离门限，对齐 Vape 的 Target distance */
    private val targetDistance by float("Target Distance", 3.5f, 1f..6f)

    /** -1 = 空闲；>=0 = 还需等待的 tick 数 */
    private var reBlockIn = -1

    @Suppress("unused")
    private val attackHandler = handler<AttackEntityEvent> { event ->
        val player = mc.player ?: return@handler
        val target = event.entity
        if (onlySword && !player.mainHandItem.isSword) return@handler
        if (!player.isBlocking) return@handler
        if (player.distanceTo(target) > targetDistance) return@handler
        if (angleTo(player, target) > targetAngle) return@handler
        if (Random.nextInt(100) >= chance) return@handler
        if (mode == Mode.MANUAL && !mc.options.keyUse.isDown) return@handler

        // 松开格挡（客户端 + 服务端各发一次，避免只断一半）
        runCatching { player.stopUsingItem() }
        runCatching { interaction.releaseUsingItem(player) }

        reBlockIn = when (mode) {
            Mode.PREDICT -> 0
            Mode.LAG -> reBlockDelay + 2
            else -> reBlockDelay
        }
    }

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        if (reBlockIn < 0) return@handler
        if (reBlockIn-- > 0) return@handler

        val player = mc.player
        if (player == null || !player.isAlive) {
            reBlockIn = -1
            return@handler
        }

        // 重新按住使用键（剑 = 格挡）
        runCatching { interaction.useItem(player, InteractionHand.MAIN_HAND) }
        reBlockIn = -1
    }

    /** 玩家视线与「玩家→目标」方向的夹角 (度) */
    private fun angleTo(player: net.minecraft.client.player.LocalPlayer, target: net.minecraft.world.entity.Entity): Float {
        val eye = player.eyePosition
        val toTarget = target.position().add(0.0, target.bbHeight * 0.5, 0.0).subtract(eye)
        if (toTarget.lengthSqr() < 1.0E-6) return 0f
        val look = player.lookAngle
        val dot = (look.x * toTarget.x + look.y * toTarget.y + look.z * toTarget.z) / toTarget.length()
        return Math.toDegrees(kotlin.math.acos(dot.coerceIn(-1.0, 1.0))).toFloat()
    }

    override fun onDisabled() {
        reBlockIn = -1
    }
}
