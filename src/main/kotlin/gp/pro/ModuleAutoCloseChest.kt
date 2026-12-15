package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.ContainerScreen

object ModuleAutoCloseChest : ClientModule("AutoCloseChest", GPCategories.ADD_PLUS), EventListener {

    private val time by int("Time", 5, 1..60)

    private var openTicks = 0
    private var wasContainer = false

    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            openTicks = 0
            wasContainer = false
            return@handler
        }

        val screen = Minecraft.getInstance().gui.screen()
        val isContainer = screen is ContainerScreen
        if (!isContainer) {
            wasContainer = false
            openTicks = 0
        } else if (!wasContainer) {
            wasContainer = true
            openTicks = 0
        } else {
            if (++openTicks >= time * 20) {
                forceClose()
                openTicks = 0
            }
        }
    }

    private fun forceClose() {
        val mc = Minecraft.getInstance()
        mc.player?.closeContainer() ?: run {
            mc.gui.setScreen(null)
        }
    }

}
