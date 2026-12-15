package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.features.module.modules.world.scaffold.ModuleScaffold
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen

/**
 * ScaffoldHook：Scaffold 开启时可勾选 AutoCloseChest，打开箱子界面后立即自动关闭。
 * 设置项 AutoCloseChest 注册在 ModuleScaffold 上（见 ModuleScaffold.kt 补丁）。
 */
object ModuleScaffoldHook : EventListener {

    private val tickHandler = handler<GameTickEvent> {
        if (!ModuleScaffold.autoCloseChest) {
            return@handler
        }

        if (!ModuleScaffold.running) {
            return@handler
        }

        val mc = Minecraft.getInstance()
        if (mc.gui.screen() is ContainerScreen) {
            mc.player?.closeContainer() ?: mc.gui.setScreen(null)
        }
    }

}
