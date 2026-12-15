package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.features.KillAuraAutoBlock
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer

object ModuleBlockRate : ClientModule("BlockRate", GPCategories.ADD_PLUS), EventListener {

    private const val COLOR_SHADOW = 0x50000000
    private const val COLOR_WHITE = -1

    private val windowTick by int("WindowTick", 20, 1..200)

    private var ring = IntArray(20)
    private var ringIdx = 0
    private var ringSum = 0
    private var shownRate = 0

    private val tickHandler = handler<GameTickEvent> {
        if (!enabled) {
            return@handler
        }

        val window = maxOf(1, windowTick)
        if (ring.size != window) {
            ring = IntArray(window)
            ringIdx = 0
            ringSum = 0
        }

        ringSum -= ring[ringIdx]
        ring[ringIdx] = if (isBlockingNow()) 1 else 0
        ringSum += ring[ringIdx]
        ringIdx = (ringIdx + 1) % window
        shownRate = ringSum * 100 / window
    }

    private val renderHandler = handler<OverlayRenderEvent> { event ->
        if (!enabled) {
            return@handler
        }

        val context = event.context
        val guiWidth = context.guiWidth()
        val guiHeight = context.guiHeight()
        val font = Minecraft.getInstance().font
        val text = "格挡率 $shownRate%"
        val textWidth = font.width(text)
        val x = guiWidth / 2 - textWidth / 2
        val y = minOf(guiHeight - 30, guiHeight / 2 - 30 + 180) - 15

        context.fill(x - 3, y - 2, x + textWidth + 3, y + 10, COLOR_SHADOW)
        context.text(font, text, x, y, COLOR_WHITE)
    }

    private fun isBlockingNow(): Boolean {
        if (KillAuraAutoBlock.blockingTicks > 0) {
            return true
        }

        val player: LocalPlayer? = Minecraft.getInstance().player
        return player != null && player.isBlocking()
    }

}
