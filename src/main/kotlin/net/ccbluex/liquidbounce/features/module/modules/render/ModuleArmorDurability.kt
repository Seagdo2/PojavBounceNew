/*
 * ModuleArmorDurability —— 右下角装备耐久显示
 *
 * 渲染玩家当前穿戴的护甲图标（未穿戴则不显示），图标下方显示剩余耐久数值。
 * 支持缩放、XY 偏移，并完整适配 HUD 编辑器。
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.render.withPush
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.item.durability
import net.minecraft.client.gui.Font
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

object ModuleArmorDurability : ClientModule(
    "ArmorDurability",
    ModuleCategories.RENDER,
    aliases = listOf("ArmorHUD", "Durability", "ArmorStatus"),
) {

    private val ARMOR_SLOTS = listOf(
        EquipmentSlot.HEAD,
        EquipmentSlot.CHEST,
        EquipmentSlot.LEGS,
        EquipmentSlot.FEET,
    )

    private val ICON = 16f
    private val GAP = 3f
    /** 数字相对图标缩小，避免 4 位数撑出 16px 列宽 */
    private const val TEXT_SCALE = 0.7f

    private val scaleValue = float("Scale", 1.0f, 0.5f..3f)
    private val scale by scaleValue
    /** 距屏幕右边缘的偏移 */
    private val posXValue = float("Pos X", 4f, 0f..2000f)
    private val posX by posXValue
    /** 距屏幕底部的偏移 */
    private val posYValue = float("Pos Y", 4f, 0f..1200f)
    private val posY by posYValue
    private val showNumbers by boolean("Show Numbers", true)
    private val shadow by boolean("Text Shadow", true)

    // ------------------------------------------------------------ 数据

    private fun wornStacks(): List<ItemStack> {
        val player = mc.player ?: return emptyList()
        return ARMOR_SLOTS.mapNotNull { slot ->
            player.getItemBySlot(slot).takeUnless { it.isEmpty }
        }
    }

    private fun durabilityText(stack: ItemStack): String =
        if (stack.maxDamage <= 0) "∞" else stack.durability.toString()

    private fun durabilityColor(stack: ItemStack): Color4b {
        if (stack.maxDamage <= 0) return Color4b(0xAA, 0xAA, 0xAA, 255)
        val ratio = stack.durability.toFloat() / stack.maxDamage.toFloat()
        return when {
            ratio > 0.6f -> Color4b(0x55, 0xFF, 0x55, 255)
            ratio > 0.3f -> Color4b(0xFF, 0xFF, 0x55, 255)
            else -> Color4b(0xFF, 0x55, 0x55, 255)
        }
    }

    private fun contentWidth(count: Int): Float =
        if (count <= 0) 0f else count * ICON + (count - 1) * GAP

    private fun contentHeight(font: Font): Float =
        if (!showNumbers) ICON else ICON + 1f + font.lineHeight * TEXT_SCALE

    // ------------------------------------------------------------ HUD 编辑器

    fun previewScale(): Float = scale

    fun applyPreviewScale(newScale: Float) {
        scaleValue.set(newScale.coerceIn(0.5f, 3f))
    }

    fun previewWidth(): Float = contentWidth(wornStacks().size) * scale

    fun previewHeight(): Float = contentHeight(mc.font) * scale

    /** 右下角锚定 → 换算为左上角坐标 */
    fun previewPos(screenW: Int, screenH: Int): FloatArray {
        val count = wornStacks().size.coerceAtLeast(1)
        val w = contentWidth(count) * scale
        val h = contentHeight(mc.font) * scale
        return floatArrayOf(screenW - w - posX, screenH - h - posY)
    }

    fun applyPreviewDrag(x: Int, y: Int, screenW: Int, screenH: Int) {
        val count = wornStacks().size.coerceAtLeast(1)
        val w = contentWidth(count) * scale
        val h = contentHeight(mc.font) * scale
        posXValue.set((screenW - x - w).coerceIn(0f, 2000f))
        posYValue.set((screenH - y - h).coerceIn(0f, 1200f))
    }

    // ------------------------------------------------------------ 渲染

    @Suppress("unused")
    private val renderHandler = handler<OverlayRenderEvent> { event ->
        val ctx = event.context
        val stacks = wornStacks()
        if (stacks.isEmpty()) return@handler

        val font = mc.font
        val s = scale
        val w = contentWidth(stacks.size)
        val h = contentHeight(font)
        val x = (ctx.guiWidth() - w * s - posX).coerceAtLeast(0f)
        val y = (ctx.guiHeight() - h * s - posY).coerceAtLeast(0f)

        ctx.pose().withPush {
            translate(x, y)
            scale(s, s)

            for ((index, stack) in stacks.withIndex()) {
                val ix = index * (ICON + GAP)
                ctx.item(stack, ix.roundToInt(), 0)

                if (!showNumbers) continue

                val text = durabilityText(stack)
                val color = durabilityColor(stack)
                // 数字在图标正下方居中（额外缩小一点以适配 16px 列宽）
                val textW = font.width(text) * TEXT_SCALE
                val tx = ix + (ICON - textW) * 0.5f
                val ty = ICON + 1f

                ctx.pose().withPush {
                    translate(tx, ty)
                    scale(TEXT_SCALE, TEXT_SCALE)
                    ctx.text(font, text, 0, 0, color.argb, shadow)
                }
            }
        }
    }
}
