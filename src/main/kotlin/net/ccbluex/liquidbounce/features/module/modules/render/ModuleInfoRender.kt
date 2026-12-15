/*
 * ModuleInfoRender —— 屏幕右上角顶部状态栏
 *
 * 固定格式:  项目名称（天蓝色）｜服务器延迟ms（单人局固定 0ms）｜FPS｜系统实时时分秒
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.ccbluex.liquidbounce.render.drawRoundedRect
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.render.withPush
import net.ccbluex.liquidbounce.utils.client.mc
import net.minecraft.client.gui.Font
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object ModuleInfoRender : ClientModule(
    "InfoRender",
    ModuleCategories.RENDER,
    aliases = listOf("Info", "TopInfo", "InfoHUD"),
) {

    private const val PROJECT_NAME = "PojavBounceNew"
    private const val SEPARATOR = " ｜ "
    private const val PAD_X = 5f
    private const val PAD_Y = 3f

    init { enabled = true }

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val NAME_COLOR = Color4b(0x87, 0xCE, 0xEB, 255) // 天蓝

    private val textColor by color("Text Color", Color4b(255, 255, 255, 255))
    private val bgColor by color("Background Color", Color4b(0, 0, 0, 255))
    private val bgOpacity by int("Background Opacity", 33, 0..100)
    private val scaleValue = float("Scale", 1.1438135f, 0.5f..2.5f)
    private val scale by scaleValue
    /** 距屏幕右边缘的偏移 */
    private val posXValue = float("Pos X", 700.97644f, 0f..2000f)
    private val posX by posXValue
    private val posYValue = float("Pos Y", 0f, 0f..1200f)
    private val posY by posYValue
    private val radius by float("Radius", 4f, 0f..16f)

    // ------------------------------------------------------------ 数据

    private fun ping(): Int {
        if (mc.hasSingleplayerServer()) return 0
        val player = mc.player ?: return 0
        return runCatching { mc.connection?.getPlayerInfo(player.uuid)?.latency ?: 0 }.getOrDefault(0)
    }

    private fun segments(): List<Pair<String, Color4b>> {
        val time = LocalTime.now().format(TIME_FORMAT)
        val white = textColor
        return listOf(
            PROJECT_NAME to NAME_COLOR,
            SEPARATOR to white,
            "${ping()}ms" to white,
            SEPARATOR to white,
            "${mc.fps}fps" to white,
            SEPARATOR to white,
            time to white,
        )
    }

    private fun contentWidth(font: Font): Float {
        var width = PAD_X * 2f
        for ((text, _) in segments()) {
            width += font.width(text).toFloat()
        }
        return width
    }

    private fun contentHeight(font: Font): Float = font.lineHeight + PAD_Y * 2f

    // ------------------------------------------------------------ HUD 编辑器

    fun previewScale(): Float = scale

    fun applyPreviewScale(newScale: Float) {
        scaleValue.set(newScale.coerceIn(0.5f, 2.5f))
    }

    /** 返回左上角坐标（右上角锚定，按当前屏幕宽度换算） */
    fun previewPos(screenW: Int): FloatArray {
        val w = contentWidth(mc.font) * scale
        return floatArrayOf(screenW - w - posX, posY)
    }

    fun applyPreviewDrag(x: Int, y: Int, screenW: Int) {
        val w = contentWidth(mc.font) * scale
        posXValue.set((screenW - x - w).coerceIn(0f, 2000f))
        posYValue.set(y.toFloat().coerceIn(0f, 1200f))
    }

    fun previewWidth(): Float = contentWidth(mc.font) * scale

    fun previewHeight(): Float = contentHeight(mc.font) * scale

    // ------------------------------------------------------------ 渲染

    @Suppress("unused")
    private val renderHandler = handler<OverlayRenderEvent> { event ->
        val ctx = event.context
        val font = mc.font
        val segs = segments()
        val s = scale

        val w = contentWidth(font)
        val h = contentHeight(font)
        val x = (ctx.guiWidth() - w * s - posX).coerceAtLeast(0f)
        val y = posY

        val alpha = (bgOpacity * 255 / 100).coerceIn(0, 255)
        ctx.drawRoundedRect(
            x, y, x + w * s, y + h * s,
            radius * s,
            fillColor = bgColor.alpha(alpha),
        )

        ctx.pose().withPush {
            translate(x, y)
            scale(s, s)

            var tx = PAD_X
            val ty = PAD_Y.toInt()
            for ((text, color) in segs) {
                ctx.text(font, text, tx.toInt(), ty, color.argb, false)
                tx += font.width(text)
            }
        }
    }
}
