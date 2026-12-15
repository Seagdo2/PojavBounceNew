/*
 * ModuleLogo —— 左上角渲染 logo_banner.png
 *
 * 默认位置与 Watermark (Pos X = 12, Pos Y = 10) 完全一致，
 * 支持 Scale 缩放与 HUD 编辑器拖拽 / 缩放。
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import kotlin.math.roundToInt

object ModuleLogo : ClientModule(
    "Logo",
    ModuleCategories.RENDER,
    aliases = listOf("LogoBanner", "ClientLogo"),
) {

    init { enabled = true }


    /** logo_banner.png 原图尺寸 1080 x 436 */
    private const val SRC_W = 1080
    private const val SRC_H = 436

    private val texture = Identifier.fromNamespaceAndPath("liquidbounce", "textures/gui/logo_banner.png")

    /** 0.16 时约 173 x 70，接近 Watermark 的视觉高度 */
    private val scaleValue = float("Scale", 0.11018519f, 0.03f..0.8f)
    private val scale by scaleValue
    private val posXValue = float("Pos X", 0f, 0f..2000f)
    private val posX by posXValue
    private val posYValue = float("Pos Y", 16f, 0f..1200f)
    private val posY by posYValue

    // ------------------------------------------------------------ HUD 编辑器

    fun previewWidth(): Float = SRC_W * scale

    fun previewHeight(): Float = SRC_H * scale

    fun previewScale(): Float = scale

    fun previewPos(): FloatArray = floatArrayOf(posX, posY)

    fun applyPreviewScale(newScale: Float) {
        scaleValue.set(newScale.coerceIn(0.03f, 0.8f))
    }

    fun applyPreviewDrag(x: Int, y: Int) {
        posXValue.set(x.toFloat().coerceIn(0f, 2000f))
        posYValue.set(y.toFloat().coerceIn(0f, 1200f))
    }

    @Suppress("unused")
    private val renderHandler = handler<OverlayRenderEvent> { event ->
        val width = previewWidth().roundToInt().coerceAtLeast(1)
        val height = previewHeight().roundToInt().coerceAtLeast(1)
        val x = posX.roundToInt()
        val y = posY.roundToInt()

        // 纹理与字体资源在资源重载期间可能不可用，失败时静默跳过即可，不能打断 HUD 渲染
        runCatching {
            event.context.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x, y,
                0f, 0f,
                width, height,
                SRC_W, SRC_H,
                SRC_W, SRC_H,
            )
        }
    }
}
