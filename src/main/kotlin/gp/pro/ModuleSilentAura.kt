/*
 * ModuleSilentAura —— 移植自 Vape 4.21 (5AP3) `gg.vape.module.combat.SilentAura`
 *
 * Vape 的 SilentAura = 「静默旋转 + 点击调度器 + 目标筛选」三件套。
 * 本实现把它们分别落到本 fork 已有的等价子系统中：
 *
 *  - 静默旋转 → RotationManager / RotationTarget (MovementCorrection.SILENT)
 *    —— 发包用旋转、屏幕不动，与 Vape 的 RotationManager/RotationControlClaim 等价
 *  - 点击调度 → 按 CPS 区间随机化的攻击计划 + 攻击冷却 (getAttackStrengthScale)
 *    —— 对应 Vape 的 SilentAuraClicker / RandomClickDelayValue
 *  - 目标筛选 → TargetTracker (FOV / HurtTime / Priority / Range)
 *    —— 对应 Vape 的 EntityTargetFilterValue / LimitValue / Entity*Comparator
 *
 * 参数名沿用 Vape 原版：Range / CPS / Max Targets / Keep Sprint / Auto Block / Visibility。
 */
package gp.pro

import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.utils.aiming.RotationManager
import net.ccbluex.liquidbounce.utils.aiming.RotationsValueGroup
import net.ccbluex.liquidbounce.utils.aiming.data.Rotation
import net.ccbluex.liquidbounce.utils.aiming.features.MovementCorrection
import net.ccbluex.liquidbounce.utils.block.SwingMode
import net.ccbluex.liquidbounce.utils.client.interaction
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.item.isSword
import net.ccbluex.liquidbounce.utils.combat.TargetPriority
import net.ccbluex.liquidbounce.utils.combat.TargetTracker
import net.ccbluex.liquidbounce.utils.combat.attackEntity
import net.ccbluex.liquidbounce.utils.kotlin.Priority
import net.minecraft.world.InteractionHand
import kotlin.random.Random

object ModuleSilentAura : ClientModule(
    "SilentAura",
    GPCategories.ADD_PLUS,
    aliases = listOf("SA", "SilentKillAura"),
) {

    private val rangeValue = float("Range", 3.0f, 1f..6f)
    private val range by rangeValue
    private val cpsMin by int("CPS Min", 8, 1..20)
    private val cpsMax by int("CPS Max", 12, 1..20)
    private val maxTargets by int("Max Targets", 1, 1..4)
    private val keepSprint by boolean("Keep Sprint", true)
    private val autoBlock by boolean("Auto Block", false)
    private val visibility by boolean("Visibility", false)
    /** 只有准心已经贴到目标附近才出手（对应 Vape 的「攻击前对准」） */
    private val requireAim by boolean("Require Aim", false)
    private val aimTolerance by float("Aim Tolerance", 8f, 1f..45f)

    private val rotations = tree(RotationsValueGroup(this, MovementCorrection.SILENT, combatSpecific = true))
    private val targetTracker = tree(TargetTracker(TargetPriority.HEALTH, rangeValue))

    private var nextAttackAt = 0L
    private var blocking = false

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        val player = mc.player ?: return@handler
        val level = mc.level ?: return@handler
        if (mc.gui.screen() != null) return@handler
        if (!player.isAlive) return@handler

        val targets = targetTracker.targets()
            .filter { entity ->
                entity.isAlive &&
                    (!visibility || player.hasLineOfSight(entity)) &&
                    entity.distanceTo(player) <= range
            }
            .take(maxTargets.coerceAtLeast(1))

        if (targets.isEmpty()) {
            targetTracker.reset()
            nextAttackAt = 0L
            releaseAutoBlock(player)
            return@handler
        }

        val primary = targets.first()
        targetTracker.target = primary

        // ---------- 1) 静默旋转 ----------
        val eyes = player.eyePosition
        val aimPoint = primary.eyePosition.let { it.add(0.0, -primary.eyeHeight * 0.15, 0.0) }
        val rotation = Rotation.lookingAt(aimPoint, eyes)
        RotationManager.setRotationTarget(
            rotations.toRotationTarget(rotation, entity = primary, considerInventory = true),
            Priority.IMPORTANT_FOR_USAGE_2,
            this,
        )

        // ---------- 2) Auto Block ----------
        if (autoBlock) maintainAutoBlock(player)

        // ---------- 3) 点击调度 ----------
        val now = System.currentTimeMillis()
        if (now < nextAttackAt) return@handler
        if (player.getAttackStrengthScale(0.5f) < 0.98f) return@handler

        if (requireAim) {
            val yawDiff = wrap(rotation.yaw - player.yRot)
            val pitchDiff = rotation.pitch - player.xRot
            if (kotlin.math.abs(yawDiff) > aimTolerance || kotlin.math.abs(pitchDiff) > aimTolerance) return@handler
        }

        var attacked = false
        for (target in targets) {
            if (target.distanceTo(player) > range) continue
            if (attackEntity(target, SwingMode.DO_NOT_HIDE, keepSprint)) attacked = true
        }

        if (attacked) {
            nextAttackAt = now + clickDelayMs()
        }
    }

    /** CPS 区间 → 随机点击间隔（毫秒），对应 Vape 的 RandomClickDelayValue */
    private fun clickDelayMs(): Long {
        val min = cpsMin.coerceAtMost(cpsMax)
        val max = cpsMax.coerceAtLeast(cpsMin)
        if (max <= 0) return 50L
        val cps = if (min == max) max.toDouble() else Random.nextDouble(min.toDouble(), max.toDouble())
        return (1000.0 / cps).toLong().coerceIn(35L, 1000L)
    }

    private fun maintainAutoBlock(player: net.minecraft.client.player.LocalPlayer) {
        if (!player.mainHandItem.isSword) return
        if (blocking && player.isBlocking) return
        runCatching { interaction.useItem(player, InteractionHand.MAIN_HAND) }
        blocking = true
    }

    private fun releaseAutoBlock(player: net.minecraft.client.player.LocalPlayer) {
        if (!blocking) return
        runCatching { player.stopUsingItem() }
        runCatching { interaction.releaseUsingItem(player) }
        blocking = false
    }

    private fun wrap(angle: Float): Float {
        var a = angle
        while (a <= -180f) a += 360f
        while (a > 180f) a -= 360f
        return a
    }

    override fun onDisabled() {
        nextAttackAt = 0L
        blocking = false
        mc.player?.let { runCatching { it.stopUsingItem() } }
    }
}
