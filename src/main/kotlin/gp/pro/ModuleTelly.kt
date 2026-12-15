/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Copyright (c) 2015 - 2026 CCBlueX
 *
 * LiquidBounce is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LiquidBounce is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 */
package gp.pro

import net.ccbluex.liquidbounce.utils.kotlin.EventPriorityConvention
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.KeyEvent
import net.ccbluex.liquidbounce.event.events.MouseButtonEvent
import net.ccbluex.liquidbounce.event.events.MovementInputEvent
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.PlayerNetworkMovementTickEvent
import net.ccbluex.liquidbounce.event.events.SprintEvent
import net.ccbluex.liquidbounce.event.events.UseCooldownEvent
import net.ccbluex.liquidbounce.event.events.WorldChangeEvent
import net.ccbluex.liquidbounce.event.events.WorldRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.movement.ModuleSafeWalk
import net.ccbluex.liquidbounce.utils.aiming.data.Rotation
import net.ccbluex.liquidbounce.utils.aiming.utils.setRotation
import net.ccbluex.liquidbounce.utils.entity.rotation
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.Telly
import net.ccbluex.liquidbounce.config.types.Value
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.BoolSetting
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.Category as HostCategory
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.DoubleSetting
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.EventBus
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.GameJoinedEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.HostRegistry
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.KeyPressEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.KeyboardInputEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.Module as HostModule
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.MousePressEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.PacketEvent as HostPacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.PlayerTickEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.Render2DEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.Render3DEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.Scaffold
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.SendPositionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.telly.host.TextRenderer
import net.ccbluex.liquidbounce.features.module.modules.world.ModuleTimer
import net.ccbluex.liquidbounce.features.module.modules.world.scaffold.ModuleScaffold
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.client.regular
import net.ccbluex.liquidbounce.utils.movement.DirectionalInput
import java.util.function.BiConsumer
import java.util.function.BooleanSupplier

/**
 * LiquidBounce 侧的宿主适配：把事件总线接到 Epsilon 版 `Telly.java`（本仓库内逐函数照搬的那份）。
 *
 * 这里只做三件事：转发事件、把脚本算出来的输入/静默俯仰写回玩家、把模块名映射到 LiquidBounce 的同名模块。
 * 脚本本体（`...movement.telly.Telly`）与 EPS 原文件逐行一致，除包名/import 与两个只读访问器外没有任何改动。
 */
object ModuleTelly : ClientModule(
    "LegitTelly",
    GPCategories.ADD_PLUS,
    aliases = listOf("LegitTelly"),
    disableOnQuit = true
) {

    private val script: Telly
        get() = Telly.INSTANCE

    /**
     * 脚本设置 ↔ ClickGUI 值的映射。必须在 `init` 之前初始化，
     * 否则 `init` 里调用 exposeScriptSettings() 时它还是 null。
     */
    private val bridged = HashMap<Any, Value<*>>()

    private var sprintDesired = false

    /**
     * 【NEW】JumpAutoPlace: 跳出去后自动检测、自动转头并对准 telly 角度,
     * 然后合成右键(按下→松开)交给 Telly 脚本内部完成激活与放置。
     * 逻辑参考 speed-telly-26.3 的 jump-detect + SpeedPitch(74.52°) 思路。
     */
    private val jumpAutoPlace by boolean("JumpAutoPlace", true)
    private var wasOnGround = true
    private var silentYawRestore: Float? = null
    private var silentPitchRestore: Float? = null

    private object SafeWalkAdapter : HostModule("SafeWalk", HostCategory.MOVEMENT) {
        override fun isEnabled(): Boolean = ModuleSafeWalk.enabled
        override fun setEnabled(state: Boolean) {
            ModuleSafeWalk.enabled = state
        }
    }

    private object TimerAdapter : HostModule("Timer", HostCategory.MOVEMENT) {
        override fun isEnabled(): Boolean = ModuleTimer.enabled
        override fun setEnabled(state: Boolean) {
            ModuleTimer.enabled = state
        }
    }

    init {
        HostRegistry.MODULES += SafeWalkAdapter
        HostRegistry.MODULES += TimerAdapter
        HostRegistry.CHAT = BiConsumer { _, message -> chat(regular("Telly | $message")) }
        Scaffold.STATE = BooleanSupplier { ModuleScaffold.enabled }
        exposeScriptSettings()
    }

    /**
     * 【NEW】把脚本（`Telly.java`）里的每一条设置原样挂到 ClickGUI。
     *
     * <p>这些设置在脚本里是用 `boolSetting(...)` / `doubleSetting(...)` 建的「宿主桩」，
     * 只存在于宿主 Module 的 settings 列表里，ClickGUI 完全看不到 —— 于是「所有参数都能调」
     * 这件事从来没成立过（只能改代码重编）。
     *
     * <p>现在按列表顺序一一映射成 LB 的 Value，并保持双向同步：
     * 面板改动 → 写回脚本；脚本改动（预设/代码）→ 面板显示同步。
     */
    private fun exposeScriptSettings() {
        for (setting in script.settings) {
            when (setting) {
                is BoolSetting -> {
                    val value = boolean(setting.name, setting.value)
                    value.onChanged { setting.value = it }
                    bridged[setting] = value
                }

                is DoubleSetting -> {
                    val value = float(
                        setting.name,
                        setting.value.toFloat(),
                        setting.min.toFloat()..setting.max.toFloat(),
                    )
                    value.onChanged { setting.value = it.toDouble() }
                    bridged[setting] = value
                }
            }
        }
    }

    /** 脚本侧改了值（例如内部强制关闭某开关）时，把面板同步过去。 */
    private fun syncBackToGui() {
        for ((setting, value) in bridged) {
            when (setting) {
                is BoolSetting -> {
                    @Suppress("UNCHECKED_CAST")
                    val v = value as? Value<Boolean> ?: continue
                    if (v.get() != setting.value) v.set(setting.value)
                }

                is DoubleSetting -> {
                    @Suppress("UNCHECKED_CAST")
                    val v = value as? Value<Float> ?: continue
                    val wanted = setting.value.toFloat()
                    if (kotlin.math.abs(v.get() - wanted) > 1.0e-4f) v.set(wanted)
                }
            }
        }
    }

    override fun onEnabled() {
        script.setEnabled(true)
    }

    override fun onDisabled() {
        script.setEnabled(false)
    }

    /** MixinMinecraft 在 `startUseItem` 前调用：激活计时与运行期间禁止本机自行放置。 */
    fun shouldSuppressBlockInteract(): Boolean =
        script.isRunning || script.isActivationPromptActive

    private var scriptTick = 0

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            return@handler
        }
        // 【NEW】JumpAutoPlace: 起跳瞬间直接接管自动化。
        // 旧实现只「转视角 + 合成一次右键」，而脚本的 beginAutomation() 只挂在
        // 「蹲下 + 边缘 + 右键」的激活流程上 → 这条分支永远触发不了自动化，
        // 表现就是开关有反应但方块一个都不放（参数无效）。
        if (jumpAutoPlace && !player.onGround() && wasOnGround && mc.options.keyUp.isDown) {
            script.beginAutomationForJump()
        }
        wasOnGround = player.onGround()
        scriptTick++
        EventBus.dispatch(script, PlayerTickEvent.Pre())
        if (scriptTick % 20 == 0) {
            syncBackToGui()
        }
    }

    @Suppress("unused")
    private val inputHandler = handler<MovementInputEvent>(priority = EventPriorityConvention.FINAL_DECISION) { event ->
        if (!enabled) {
            return@handler
        }

        val input = event.directionalInput
        val scriptEvent = KeyboardInputEvent().apply {
            setForward((if (input.forwards) 1.0f else 0.0f) + (if (input.backwards) -1.0f else 0.0f))
            setStrafe((if (input.left) 1.0f else 0.0f) + (if (input.right) -1.0f else 0.0f))
            setJump(event.jump)
            setSneak(event.sneak)
            setSprint(mc.options.keySprint.isDown)
        }

        EventBus.dispatch(script, scriptEvent)

        event.directionalInput = DirectionalInput(
            forwards = scriptEvent.forward > 0.01f,
            backwards = scriptEvent.forward < -0.01f,
            left = scriptEvent.strafe > 0.01f,
            right = scriptEvent.strafe < -0.01f
        )
        event.jump = scriptEvent.isJump
        event.sneak = scriptEvent.isSneak
        sprintDesired = scriptEvent.isSprint
    }

    /**
     * 【NEW】FastPlace 同款入口：在「玩家式点击」窗口内把右键冷却覆写成设定值。
     *
     * <p>与 `ModuleFastPlace` 的 `UseCooldownEvent` 处理是同一套机制 —— 不去 hack
     * `Minecraft.rightClickDelay`，而是让原版 `startUseItem()` 自己读到 0 冷却。
     * 这样点击节奏完全由 `Click CPS` 控制，发包与冷却在服务端看都和真人一致。
     */
    @Suppress("unused")
    private val useCooldownHandler = handler<UseCooldownEvent> { event ->
        if (enabled && script.isClickWindowActive) {
            event.cooldown = script.clickCooldownTicks()
        }
    }

    @Suppress("unused")
    private val sprintHandler = handler<SprintEvent> { event ->
        if (enabled && event.source == SprintEvent.Source.INPUT) {
            event.sprint = sprintDesired
        }
    }

    @Suppress("unused")
    private val networkMoveHandler = handler<PlayerNetworkMovementTickEvent> { event ->
        if (!enabled) {
            return@handler
        }
        val player = player

        when (event.state) {
            EventState.PRE -> {
                val sendPosition = SendPositionEvent()
                EventBus.dispatch(script, sendPosition)
                if (sendPosition.isYawSet) {
                    silentYawRestore = player.yRot
                    player.yRot = sendPosition.yaw
                    player.yHeadRot = sendPosition.yaw
                }
                if (sendPosition.isPitchSet) {
                    silentPitchRestore = player.xRot
                    player.xRot = sendPosition.pitch
                }
            }

            EventState.POST -> {
                silentYawRestore?.let { player.yRot = it; player.yHeadRot = it }
                silentPitchRestore?.let { player.xRot = it }
                silentYawRestore = null
                silentPitchRestore = null
                EventBus.dispatch(script, PlayerTickEvent.Post())
                // ChangeLook：玩家 tick 结束后把上一 tick 的角度写回 yRotO/xRotO，
                // 由原版 getViewYRot(partialTicks) 做逐帧插值（相机连续转，而不是每 tick 一跳）
                script.applyChangeLookCameraInterpolation()
                // 原版那个「渲染帧回调」是在本 tick 移动已发完、下一 tick 之前跑的。
                // 这里放在 POST（发包之后）正好是同一相位，且不进入真正的渲染通道。
                EventBus.dispatch(script, Render3DEvent())
            }
        }
    }

    @Suppress("unused")
    private val packetHandler = handler<PacketEvent> { event ->
        if (!enabled) {
            return@handler
        }
        val scriptEvent = if (event.origin == TransferOrigin.OUTGOING) {
            HostPacketEvent.Send(event.packet)
        } else {
            HostPacketEvent.Receive(event.packet)
        }
        if (EventBus.dispatch(script, scriptEvent)) {
            event.cancelEvent()
        }
    }

    /**
     * 【修复】把 2D 渲染事件真正接上。
     *
     * 旧版宿主只派发了 Render3DEvent，脚本里的 onRender2D 永远收不到，
     * 于是「红/绿激活提示」和「屏幕底部诊断行」一行字都画不出来 —— 玩家全程瞎打。
     */
    @Suppress("unused")
    private val overlayHandler = handler<OverlayRenderEvent> { event ->
        if (!enabled) {
            return@handler
        }
        EventBus.dispatch(script, Render2DEvent.Level())
        val pending = TextRenderer.takePending()
        if (pending.isNotEmpty()) {
            val font = mc.font
            for (line in pending) {
                event.context.text(font, line.text, line.x, line.y, line.argb)
            }
        }
    }

    @Suppress("unused")
    private val keyHandler = handler<KeyEvent> { event ->
        if (!enabled) {
            return@handler
        }
        EventBus.dispatch(script, KeyPressEvent(event.key.value, event.action))
    }

    @Suppress("unused")
    private val mouseHandler = handler<MouseButtonEvent> { event ->
        if (!enabled) {
            return@handler
        }
        EventBus.dispatch(script, MousePressEvent(event.button, event.action))
    }

    @Suppress("unused")
    private val worldChangeHandler = handler<WorldChangeEvent> {
        if (!enabled) {
            return@handler
        }
        EventBus.dispatch(script, GameJoinedEvent())
    }
}
