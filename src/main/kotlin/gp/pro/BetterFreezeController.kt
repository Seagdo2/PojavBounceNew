package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.ModuleToggleEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.ModuleFreeze

/**
 * BetterFreeze：在 Freeze 模块上循环开关，实现"一秒冻结三跳"式的更好冻结体验。
 * 设置项 BetterFreeze 注册在 ModuleFreeze 上（见 ModuleFreeze.kt 补丁）。
 */
object BetterFreezeController : EventListener {

    private var tick = 0
    private var started = false
    private var controllerOff = false
    private var internalToggle = false
    private var userDisabled = false

    private val tickHook = handler<GameTickEvent> {
        if (!ModuleFreeze.betterFreeze) {
            resetCycle()
            return@handler
        }

        if (userDisabled) {
            return@handler
        }

        if (!ModuleFreeze.enabled) {
            if (!controllerOff) {
                if (started) {
                    resetCycle()
                    return@handler
                }
                started = true
                tick = 0
                setFreeze(true)
            }
        } else if (!started) {
            started = true
            tick = 0
            controllerOff = false
        }

        tick++
        if (tick == 3) {
            setFreeze(true)
        } else if (tick > 19) {
            tick = 0
            setFreeze(false)
        }
    }

    private val toggleHook = handler<ModuleToggleEvent> { event ->
        if (event.moduleName == "Freeze" && !internalToggle) {
            if (event.enabled) {
                userDisabled = false
                started = true
                tick = 0
                controllerOff = false
            } else {
                userDisabled = true
                started = false
                controllerOff = false
                tick = 0
            }
        }
    }

    private fun setFreeze(state: Boolean) {
        if (ModuleFreeze.enabled == state) {
            controllerOff = !state
            return
        }

        internalToggle = true
        try {
            ModuleFreeze.enabled = state
        } finally {
            internalToggle = false
        }
        controllerOff = !state
    }

    private fun resetCycle() {
        started = false
        controllerOff = false
        tick = 0
    }

}
