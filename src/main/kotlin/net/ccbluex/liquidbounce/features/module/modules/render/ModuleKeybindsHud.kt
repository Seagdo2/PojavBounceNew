/*
 * ModuleKeybindsHud —— 左上角（Logo 下方）快捷键列表
 *
 * 展示格式:
 *   Keybinds
 *   功能名称 【绑定按键】
 *   ...
 *   超出最大行数时以 "......" 结尾
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import com.mojang.blaze3d.platform.InputConstants
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.ccbluex.liquidbounce.features.module.ModuleManager
import net.ccbluex.liquidbounce.render.drawRoundedRect
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.render.withPush
import net.ccbluex.liquidbounce.utils.client.mc
import net.minecraft.client.gui.Font
import kotlin.math.max

object ModuleKeybindsHud : ClientModule(
    "Keybinds",
    ModuleCategories.RENDER,
    aliases = listOf("KeybindsHUD", "Binds", "KeybindsList"),
) {

    private const val HEADER = "Keybinds"
    private const val ELLIPSIS = "......"
    private const val PAD_X = 4f
    private const val PAD_Y = 3f

    private val scaleValue = float("Scale", 1.0f, 0.5f..2.5f)
    private val scale by scaleValue
    private val posXValue = float("Pos X", 12f, 0f..2000f)
    private val posX by posXValue
    /** Logo 默认 10 + 高约 70，这里默认紧贴其下方 */
    private val posYValue = float("Pos Y", 88f, 0f..1200f)
    private val posY by posYValue
    private val maxLines by int("Max Lines", 8, 1..30)
    private val bgColor by color("Background Color", Color4b(0, 0, 0, 255))
    private val bgOpacity by int("Background Opacity", 100, 0..100)
    private val radius by float("Radius", 4f, 0f..16f)
    private val textColor by color("Text Color", Color4b(255, 255, 255, 255))

    // ------------------------------------------------------------ 数据

    /** 读取客户端内所有已绑定的功能，按名称排序 */
    private fun collectBinds(): List<String> {
        val rows = ArrayList<String>(64)
        for (module in ModuleManager) {
            val key = module.bind.boundKey
            if (key == InputConstants.UNKNOWN) continue
            val keyName = runCatching { key.displayName.string }.getOrNull()?.takeIf { it.isNotBlank() } ?: continue
            rows.add("${module.name} 【$keyName】")
        }
        rows.sortBy { it.lowercase() }
        return rows
    }

    /** 应用最大行数限制，超出行数时最后一行替换为省略号 */
    private fun visibleRows(): List<String> {
        val all = collectBinds()
        val limit = maxLines.coerceAtLeast(1)
        if (all.size <= limit) return all
        // 留一行给省略号
        return all.take((limit - 1).coerceAtLeast(0)) + ELLIPSIS
    }

    private fun lineHeight(font: Font): Float = font.lineHeight + 1.5f

    private fun contentWidth(font: Font, rows: List<String>): Float {
        var w = font.width(HEADER).toFloat()
        for (row in rows) w = max(w, font.width(row).toFloat())
        return w + PAD_X * 2f
    }

    private fun contentHeight(font: Font, rows: List<String>): Float =
        PAD_Y * 2f + lineHeight(font) * (rows.size + 1)

    // ------------------------------------------------------------ HUD 编辑器

    fun previewPos(): FloatArray = floatArrayOf(posX, posY)

    fun previewScale(): Float = scale

    fun applyPreviewScale(newScale: Float) {
        scaleValue.set(newScale.coerceIn(0.5f, 2.5f))
    }

    fun applyPreviewDrag(x: Int, y: Int) {
        posXValue.set(x.toFloat().coerceIn(0f, 2000f))
        posYValue.set(y.toFloat().coerceIn(0f, 1200f))
    }

    fun previewWidth(): Float {
        val font = mc.font
        return contentWidth(font, visibleRows()) * scale
    }

    fun previewHeight(): Float {
        val font = mc.font
        return contentHeight(font, visibleRows()) * scale
    }

    // ------------------------------------------------------------ 渲染

    @Suppress("unused")
    private val renderHandler = handler<OverlayRenderEvent> { event ->
        val ctx = event.context
        val font = mc.font
        val rows = visibleRows()
        if (rows.isEmpty()) return@handler

        val s = scale
        val w = contentWidth(font, rows)
        val h = contentHeight(font, rows)
        val x = posX
        val y = posY

        val alpha = (bgOpacity * 255 / 100).coerceIn(0, 255)
        ctx.drawRoundedRect(
            x, y, x + w * s, y + h * s,
            radius * s,
            fillColor = bgColor.alpha(alpha),
        )

        val fg = textColor.argb
        ctx.pose().withPush {
            translate(x, y)
            scale(s, s)

            var ty = PAD_Y
            ctx.text(font, HEADER, PAD_X.toInt(), ty.toInt(), fg, false)
            ty += lineHeight(font)

            for (row in rows) {
                ctx.text(font, row, PAD_X.toInt(), ty.toInt(), fg, false)
                ty += lineHeight(font)
            }
        }
    }
}
