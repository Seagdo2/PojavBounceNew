package net.ccbluex.liquidbounce.render

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.modules.render.nametags.NametagRenderState
import net.ccbluex.liquidbounce.features.module.modules.render.nametags.drawNametag
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB

/**
 * 【NEW】第三人称 (F5) 时渲染自己的头顶名字标签 (复用 Nametags 的
 * NametagRenderState.calculateScreenPos 投影 + drawNametag 绘制),
 * 并在名字最前方绘制 icon_64x64.png 图标 (大小≈一个字母)。
 */
object SelfNametagRenderer : EventListener {

    private val state = NametagRenderState()
    private val icon = Identifier.fromNamespaceAndPath("liquidbounce", "icon_64x64.png")

    @Suppress("unused")
    private val overlayRenderHandler = handler<OverlayRenderEvent> { event ->
        val player = mc.player ?: return@handler
        // 仅第三人称
        if (mc.options.cameraType.isFirstPerson) return@handler
        val cameraPos = mc.gameRenderer.mainCamera().position()
        val distance = cameraPos.distanceTo(player.position()).toFloat()
        if (distance < 1.5f) return@handler
        state.update(player, 1f, distance)
        val pos = state.calculateScreenPos(event.tickDelta) ?: return@handler
        val context = event.context
        context.drawNametag(state, pos.x, pos.y)

        // 名字最前方的图标 (一个字母大小)
        val font = mc.font
        val name = player.name.string
        val textW = font.width(name)
        val iconSize = font.lineHeight
        val ix = (pos.x - textW / 2f - iconSize - 3f).toInt()
        val iy = pos.y.toInt()
        runCatching {
            context.blit(
                RenderPipelines.GUI_TEXTURED, icon,
                ix, iy, 0f, 0f, iconSize, iconSize, 64, 64, 64, 64,
            )
        }
    }
}
