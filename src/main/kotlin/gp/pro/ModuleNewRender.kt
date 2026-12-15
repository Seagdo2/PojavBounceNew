/*
 * ModuleNewRender —— Add+ 分类视觉功能
 *
 * 三条特效都挂在第一人称手持物品上：
 *   · 描边 (Outline)  —— 只画线，不再填面（旧版填充面就是"多余白色假方块"的来源）
 *   · 裂纹 (Crack)    —— 只画极细线段，不再画白色小方块
 *   · 流星 (Meteor)   —— 围绕右手做 3D 环绕，质感对齐 KillAura 的 Ghost 特效：
 *                        无深度测试 + 加性发光 + 拖尾衰减 + 头部亮核
 *
 * 坐标系：26.3 的 WorldRenderEnvironment 是**相机相对坐标**，所有几何体都要先减去
 * `event.camera.position()`。旧实现把世界坐标直接丢进去，整块特效被画到相机原点
 * 外几千格 —— 这是"模块开了但什么都看不到"的根因。
 *
 * 右手锚点：用摄像机基向量（前 / 右 / 上）定位，而不是玩家 lookAngle。
 * 这样视角怎么甩，特效都稳定贴在屏幕右下角的手部位置，不会跑到画面左边。
 */
package gp.pro

import net.ccbluex.liquidbounce.event.events.WorldRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.render.ClientRenderPipelines
import net.ccbluex.liquidbounce.render.WorldRenderEnvironment
import net.ccbluex.liquidbounce.render.addVertex
import net.ccbluex.liquidbounce.render.drawCustomMesh
import net.ccbluex.liquidbounce.render.drawLinesWithWidth
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.render.engine.type.Vec3f
import net.ccbluex.liquidbounce.render.renderEnvironment
import net.ccbluex.liquidbounce.render.setColor
import net.ccbluex.liquidbounce.render.withPositionRelativeToCamera
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.math.toRadians
import net.minecraft.world.phys.Vec3
import kotlin.math.cos
import kotlin.math.sin

object ModuleNewRender : ClientModule("NewRender", GPCategories.ADD_PLUS) {

    // ---------------------------------------------------------------- 描边
    private val outlineEnabled by boolean("Outline", true)
    private val outlineColor by color("Outline Color", Color4b(255, 255, 255, 200))
    private val borderSize by float("Border Size", 1.6f, 0.5f..4f)

    // ---------------------------------------------------------------- 裂纹
    private val crackEnabled by boolean("Crack", true)
    private val crackCount by int("Crack Count", 6, 0..20)
    private val crackColor by color("Crack Color", Color4b(255, 255, 255, 150))

    // ---------------------------------------------------------------- 流星
    private val meteorEnabled by boolean("Meteor", true)
    private val meteorColor by color("Meteor Color", Color4b(255, 255, 255))
    private val meteorCount by int("Meteor Count", 4, 1..12)
    private val meteorSize by float("Meteor Size", 1f, 0.2f..4f)
    private val meteorSpeed by float("Meteor Speed", 1f, 0.1f..5f)
    private val meteorRadius by float("Meteor Radius", 0.30f, 0.10f..0.80f)
    private val meteorTrail by int("Meteor Trail", 8, 1..20)
    private val meteorTilt by float("Meteor Tilt", 0.45f, 0f..1f)
    private val meteorOnAttack by boolean("Meteor On Attack", false)

    /** 手部锚点偏移（屏幕右下） */
    private val handForward by float("Hand Forward", 0.55f, 0.10f..1.20f)
    private val handRight by float("Hand Right", 0.34f, 0.00f..0.90f)
    private val handDown by float("Hand Down", 0.30f, 0.00f..1.00f)

    private val EDGES = arrayOf(
        intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(2, 3), intArrayOf(3, 0),
        intArrayOf(4, 5), intArrayOf(5, 6), intArrayOf(6, 7), intArrayOf(7, 4),
        intArrayOf(0, 4), intArrayOf(1, 5), intArrayOf(2, 6), intArrayOf(3, 7),
    )

    @Suppress("unused")
    private val renderHandler = handler<WorldRenderEvent> { event ->
        val level = mc.level ?: return@handler

        val camera = event.camera
        val camPos = camera.position()

        // 摄像机基向量（不跟玩家 lookAngle 走，保证特效锁在画面右下）
        // 26.3 的 Camera#yRot()/xRot() 返回 Float，toRadians 只有 Double 重载
        val yaw = camera.yRot().toDouble().toRadians()
        val pitch = camera.xRot().toDouble().toRadians()
        val forward = Vec3(-sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
        // 【FIX 仍然渲染在屏幕左侧】右手向量算反了。
        // MC 坐标是右手系 (X 东 / Y 上 / Z 南)：面朝 +Z(南) 时，右手边是 -X(西)。
        // 由 right = forward × up(0,1,0) 可得 right = (-forward.z, 0, forward.x)，
        // 代入水平分量就是 (-cos yaw, 0, -sin yaw)。原来写的是它的相反数 (= 左手边)，
        // 所以整套特效一直贴在屏幕左边。这里改回正确符号，up 由 right×forward 重算，自洽。
        val right = Vec3(-cos(yaw), 0.0, -sin(yaw))
        var up = right.cross(forward).normalize()
        if (up.y < 0) up = up.scale(-1.0)

        val handWorld = camPos
            .add(forward.scale(handForward.toDouble()))
            .add(right.scale(handRight.toDouble()))
            .add(up.scale(-handDown.toDouble()))

        val center = handWorld.subtract(camPos)
        val time = level.gameTime / 20.0
        val attacking = mc.options.keyAttack.isDown

        event.renderEnvironment {
            val half = 0.085 + 0.035 * borderSize.coerceIn(0.5f, 4f)
            val corners = arrayOf(
                center.add(-half, -half, -half), center.add(half, -half, -half),
                center.add(half, -half, half), center.add(-half, -half, half),
                center.add(-half, half, -half), center.add(half, half, -half),
                center.add(half, half, half), center.add(-half, half, half),
            )

            // ---------- 描边：只画 12 条棱，不填面 ----------
            if (outlineEnabled) {
                val w = 1.0f + borderSize.coerceIn(0.5f, 4f) * 0.5f
                for (edge in EDGES) {
                    drawLinesWithWidth(
                        outlineColor.argb, w,
                        toVec3f(corners[edge[0]]), toVec3f(corners[edge[1]]),
                    )
                }
            }

            // ---------- 裂纹：极细线段，绝不画方块 ----------
            if (crackEnabled && crackCount > 0) {
                for (i in 0 until crackCount) {
                    val a = sin(i * 12.9898) * 0.5 + 0.5
                    val b = sin(i * 78.233) * 0.5 + 0.5
                    val c3 = sin(i * 37.719) * 0.5 + 0.5
                    val face = i % 6
                    val px = when (face) {
                        0 -> center.x - half
                        1 -> center.x + half
                        else -> center.x + (a - 0.5) * 2 * half
                    }
                    val pz = when (face) {
                        2 -> center.z - half
                        3 -> center.z + half
                        else -> center.z + (b - 0.5) * 2 * half
                    }
                    val py = center.y + (c3 - 0.5) * 2 * half
                    val len = 0.02 + a * 0.045
                    drawLinesWithWidth(
                        crackColor.argb, 0.7f,
                        toVec3f(Vec3(px, py - len, pz)), toVec3f(Vec3(px, py + len, pz)),
                    )
                }
            }

            // ---------- 流星：Ghost 质感 3D 环绕 ----------
            if (meteorEnabled && (!meteorOnAttack || attacking)) {
                drawMeteor(center, right, up, forward, time)
            }
        }
    }

    /**
     * 3D 环绕：以手部为圆心，在「右-上」平面做主轴，再沿 forward 拉出椭圆，
     * 看起来是真的绕着手上物品转，而不是贴在屏幕上的一条弧。
     */
    private fun WorldRenderEnvironment.drawMeteor(
        center: Vec3, right: Vec3, up: Vec3, forward: Vec3, time: Double,
    ) {
        val n = meteorCount
        val radius = meteorRadius.toDouble()
        val tilt = meteorTilt.toDouble()
        val baseAngle = time * meteorSpeed * 1.7
        val baseSize = 0.008 + 0.006 * meteorSize

        for (i in 0 until n) {
            val phase = baseAngle + i * (Math.PI * 2 / n)

            for (tail in meteorTrail downTo 0) {
                val lag = tail * 0.055 * meteorSpeed
                val angle = phase - lag
                val tailFade = 1.0 - tail.toDouble() / (meteorTrail + 1)

                val r = radius * (1.0 + 0.05 * sin(angle * 3 + i))
                val p = center
                    .add(right.scale(cos(angle) * r))
                    .add(up.scale(sin(angle) * r * tilt))
                    .add(forward.scale(sin(angle * 2 + i) * r * 0.18))

                val alpha = (255 * tailFade * tailFade).toInt().coerceIn(8, 255)
                val c = Color4b(meteorColor.r, meteorColor.g, meteorColor.b, alpha)

                if (tail == 0) {
                    drawGlowOrb(p, baseSize * (0.85 + 0.3 * meteorSize), c)
                } else {
                    val prevAngle = angle - 0.055 * meteorSpeed
                    val pr = radius * (1.0 + 0.05 * sin(prevAngle * 3 + i))
                    val pPrev = center
                        .add(right.scale(cos(prevAngle) * pr))
                        .add(up.scale(sin(prevAngle) * pr * tilt))
                        .add(forward.scale(sin(prevAngle * 2 + i) * pr * 0.18))
                    val w = (0.6f + 2.2f * tailFade.toFloat() * meteorSize).coerceIn(0.4f, 4f)
                    drawLinesWithWidth(c.argb, w, toVec3f(pPrev), toVec3f(p))
                }
            }
        }
    }

    /** 无深度测试的发光圆点：中心亮、边缘透明，做加性发光感 */
    private fun WorldRenderEnvironment.drawGlowOrb(at: Vec3, size: Double, color: Color4b) {
        withPositionRelativeToCamera(at) {
            val segments = 14
            drawCustomMesh(ClientRenderPipelines.triangleStrip(noDepthTest = true)) { pose ->
                for (i in 0..segments) {
                    val a = i.toDouble() / segments * Math.PI * 2
                    addVertex(pose, 0.0, 0.0, 0.0).setColor(color.fade(0.85f))
                    addVertex(pose, cos(a) * size, sin(a) * size, 0.0).setColor(color.fade(0.02f))
                }
            }
        }
    }

    private fun toVec3f(v: Vec3) = Vec3f(v.x.toFloat(), v.y.toFloat(), v.z.toFloat())
}