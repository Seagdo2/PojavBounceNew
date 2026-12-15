/*
 * ModuleAimAssist —— 移植自 Vape 4.21 (5AP3) `gg.vape.module.combat.AimAssist`
 *
 * 目标: 在玩家正常游玩时「轻微」把准心拉向目标（legit 风格），
 * 不接管输入、不伪造点击，所以移动端与电脑端口径一致。
 *
 * 参数对齐 Vape 原版: Range / Horizontal Speed / Vertical Speed / Smoothing /
 * Randomization / Only While Clicking / Visibility Check，另外复用 LB 的
 * TargetTracker（FOV / HurtTime / Priority 一组设置）。
 */
package gp.pro

import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.utils.aiming.data.Rotation
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.combat.TargetPriority
import net.ccbluex.liquidbounce.utils.combat.TargetTracker
import kotlin.math.abs
import kotlin.random.Random

object ModuleAimAssist : ClientModule(
    "AimAssist",
    GPCategories.ADD_PLUS,
    aliases = listOf("AA", "Aim"),
) {

    private val rangeValue = float("Range", 4.5f, 1f..8f)
    private val range by rangeValue
    /** 每 tick 最大水平转角 (度) */
    private val horizontalSpeed by float("Horizontal Speed", 12f, 0.5f..90f)
    /** 每 tick 最大俯仰转角 (度) */
    private val verticalSpeed by float("Vertical Speed", 9f, 0.5f..90f)
    /** 0 = 立即贴上去, 0.95 = 几乎不动 */
    private val smoothing by float("Smoothing", 0.45f, 0f..0.95f)
    /** 抖动幅度 (度)，模仿真人手抖 */
    private val randomization by float("Randomization", 0.35f, 0f..3f)
    private val onlyWhileClicking by boolean("Only While Clicking", false)
    private val visibilityCheck by boolean("Visibility Check", true)
    private val aimAtEyes by boolean("Aim At Eyes", true)
    /** 对齐 Vape 的 Aim Vertically：关闭时只修水平转角 */
    private val aimVertically by boolean("Aim Vertically", true)
    /** 目标已经在准心里这个角度内就不再修准心，避免和玩家抢鼠标 */
    private val deadZone by float("Dead Zone", 0.6f, 0f..5f)

    private val targetTracker = tree(TargetTracker(TargetPriority.DISTANCE, rangeValue))

    private var jitterYaw = 0f
    private var jitterPitch = 0f
    private var jitterUntil = 0L

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        val player = mc.player ?: return@handler
        if (mc.gui.screen() != null) return@handler
        if (onlyWhileClicking && !mc.options.keyAttack.isDown) return@handler

        val target = targetTracker.selectFirst { entity ->
            entity.isAlive && (!visibilityCheck || player.hasLineOfSight(entity))
        } ?: return@handler

        val eyes = player.eyePosition
        val point = if (aimAtEyes) target.eyePosition else target.position().add(0.0, target.bbHeight * 0.5, 0.0)
        val desired = Rotation.lookingAt(point, eyes)

        val yawDelta = wrap(desired.yaw - player.yRot)
        val pitchDelta = desired.pitch - player.xRot
        if (abs(yawDelta) <= deadZone && abs(pitchDelta) <= deadZone) return@handler

        refreshJitter()

        val factor = 1f - smoothing.coerceIn(0f, 0.95f)
        val yawStep = (yawDelta * factor).coerceIn(-horizontalSpeed, horizontalSpeed) + jitterYaw
        val pitchStep = (pitchDelta * factor).coerceIn(-verticalSpeed, verticalSpeed) + jitterPitch

        player.yRot += yawStep
        if (aimVertically) {
            player.xRot = (player.xRot + pitchStep).coerceIn(-89f, 89f)
        }
    }

    /** 抖动每 90~160ms 重新采样一次，然后逐 tick 衰减，避免"机械感" */
    private fun refreshJitter() {
        val now = System.currentTimeMillis()
        if (now >= jitterUntil) {
            jitterUntil = now + Random.nextLong(90L, 160L)
            jitterYaw = ((Random.nextFloat() - 0.5f) * 2f) * randomization
            jitterPitch = ((Random.nextFloat() - 0.5f) * 2f) * randomization * 0.6f
        } else {
            jitterYaw *= 0.55f
            jitterPitch *= 0.55f
        }
    }

    private fun wrap(angle: Float): Float {
        var a = angle
        while (a <= -180f) a += 360f
        while (a > 180f) a -= 360f
        return a
    }

    override fun onDisabled() {
        jitterYaw = 0f
        jitterPitch = 0f
        jitterUntil = 0L
    }
}
