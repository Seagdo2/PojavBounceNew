/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Native port of Search.svelte: a centered pill, 600px wide, top offset
 * 70px, corner radius 30 while empty, 10 (top corners only, visually) once
 * results are showing below it - see the source's
 * `border-radius: {results.length ? 10 : 30}px`.
 */
package net.ccbluex.liquidbounce.render.clickgui.widget

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleClickGui
import com.mojang.blaze3d.platform.InputConstants
import net.ccbluex.liquidbounce.render.clickgui.ClickGuiPalette
import net.ccbluex.liquidbounce.render.clickgui.GuiRender2D
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

class NativeSearchBar(
    private val allModules: () -> Collection<ClientModule>,
    /** Bug fix: right-clicking a result used to just toggle it (identical to
     * left-click) instead of locating it. Locating needs the panel list,
     * which only NativeClickGuiScreen has, so that's handled there - this
     * callback is how a right-click reaches it. */
    private val onLocate: (ClientModule) -> Unit,
) {

    companion object {
        /** 【尺寸对齐 ClickGuiScreen】搜索框 600x30 → 180x18 */
        const val WIDTH = 180
        const val TOP = 6
        const val HEIGHT = 18
        /** 【尺寸对齐 ClickGuiScreen】结果行 22 → 17 */
        const val ROW_HEIGHT = 17
        const val MAX_RESULTS = 8
    }

    var query: String = ""
        private set

    /**
     * 【FIX 输入法】输入逻辑改用原版 EditBox(与 26.3 世界存档搜索框同一套):
     * 通过 setResponder 回写 query, charTyped/keyPressed 走 EditBox 标准管线,
     * 输入法(IME)提交的文本可以正常进入搜索框。
     */
    private var editBox: EditBox? = null

    var focused: Boolean
        get() = editBox?.isFocused ?: false
        set(value) {
            editBox?.setFocused(value)
        }

    /** 由 NativeClickGuiScreen.init() 调用 (需要 Font) */
    fun initBox() {
        if (editBox != null) return
        val font = Minecraft.getInstance().font
        val box = EditBox(font, 0, TOP, WIDTH, HEIGHT, Component.literal("Search modules..."))
        box.setBordered(false)
        box.setMaxLength(48)
        box.setTextColor(ClickGuiPalette.TEXT)
        box.setResponder { value ->
            if (query != value) {
                query = value
                refresh()
            }
        }
        editBox = box
    }

    /** 每帧同步位置(窗口/缩放变化时保持对齐) */
    private fun syncBoxPosition(screenWidth: Int) {
        editBox?.setPosition(centerX(screenWidth), TOP)
    }

    private var results: List<ClientModule> = emptyList()

    private fun refresh() {
        results = if (query.isBlank()) {
            emptyList()
        } else {
            allModules()
                .filter { mod ->
                    mod.name.contains(query, ignoreCase = true) ||
                        mod.aliases.any { it.contains(query, ignoreCase = true) }
                }
                .sortedBy { it.name.length }
                .take(MAX_RESULTS)
        }
    }

    fun centerX(screenWidth: Int): Int = (screenWidth - WIDTH) / 2

    fun render(gfx: GuiGraphicsExtractor, screenWidth: Int, mouseX: Int, mouseY: Int) {
        val x = centerX(screenWidth)
        val y = TOP
        val hasResults = results.isNotEmpty()
        val radius = if (hasResults) 10 else HEIGHT / 2
        val glass = ModuleClickGui.glassMode
        val bg = if (glass) ClickGuiPalette.GLASS_SEARCH_BG else ClickGuiPalette.SEARCH_BG

        GuiRender2D.dropShadow(gfx, x, y, WIDTH, HEIGHT, radius, ClickGuiPalette.SEARCH_SHADOW)
        GuiRender2D.fillRoundedRect(gfx, x, y, WIDTH, HEIGHT, radius, bg)
        if (glass) GuiRender2D.frostOverlay(gfx, x, y, WIDTH, HEIGHT)
        if (focused) {
            GuiRender2D.strokeRoundedRect(gfx, x, y, WIDTH, HEIGHT, radius, 1, ClickGuiPalette.SEARCH_BORDER)
        } else if (glass) {
            GuiRender2D.strokeRoundedRect(gfx, x, y, WIDTH, HEIGHT, radius, 1, ClickGuiPalette.GLASS_EDGE_HIGHLIGHT)
        }

        val font = Minecraft.getInstance().font
        syncBoxPosition(screenWidth)
        val value = editBox?.getValue() ?: ""
        val shown = if (value.isEmpty() && !focused) "\u00A77Search modules..." else value + if (focused) "\u00A77_" else ""
        gfx.text(font, shown, x + 16, y + (HEIGHT - font.lineHeight) / 2, ClickGuiPalette.TEXT, false)

        if (!hasResults) return

        val resultsY = y + HEIGHT
        val resultsH = results.size * ROW_HEIGHT + 6
        GuiRender2D.fillRoundedRect(gfx, x, resultsY, WIDTH, resultsH, 10, bg)
        if (glass) GuiRender2D.frostOverlay(gfx, x, resultsY, WIDTH, resultsH)
        GuiRender2D.line(gfx, x + 12, resultsY, x + WIDTH - 12, resultsY, 2, ClickGuiPalette.SEARCH_BORDER)

        var rowY = resultsY + 6
        for (module in results) {
            val hovered = mouseX in x..(x + WIDTH) && mouseY in rowY..(rowY + ROW_HEIGHT)
            if (hovered) gfx.fill(x + 4, rowY, x + WIDTH - 4, rowY + ROW_HEIGHT, ClickGuiPalette.MODULE_HOVER_BG)
            val color = if (module.enabled) ClickGuiPalette.MODULE_ENABLED else ClickGuiPalette.TEXT
            gfx.text(font, GuiRender2D.ellipsize(gfx, module.name, WIDTH - 32), x + 16, rowY + 6, color, false)
            rowY += ROW_HEIGHT
        }
    }

    fun mouseClicked(screenWidth: Int, mouseX: Int, mouseY: Int, button: Int): Boolean {
        val x = centerX(screenWidth)
        if (mouseX in x..(x + WIDTH) && mouseY in TOP..(TOP + HEIGHT)) {
            focused = true
            return true
        }
        if (results.isNotEmpty()) {
            val resultsY = TOP + HEIGHT
            var rowY = resultsY + 6
            for (module in results) {
                if (mouseX in x..(x + WIDTH) && mouseY in rowY..(rowY + ROW_HEIGHT)) {
                    if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                        // Bug fix: this used to fall through to the same
                        // `enabled = !enabled` as left-click below, so right-
                        // clicking a result just toggled it too. Right-click
                        // now locates the module instead: jump to its panel,
                        // scroll it into view there, and highlight it - then
                        // close the search UI so the panel is visible.
                        onLocate(module)
                        query = ""
                        refresh()
                        focused = false
                        return true
                    }
                    module.enabled = !module.enabled
                    return true
                }
                rowY += ROW_HEIGHT
            }
        }
        focused = false
        return false
    }

    fun charTyped(event: CharacterEvent): Boolean {
        if (!focused) return false
        return runCatching { editBox?.charTyped(event) ?: false }.getOrDefault(false)
    }

    /**
     * Accept SDL scancode ([key]), platform keycode ([keycode]), and legacy GLFW
     * codes so backspace/escape work on desktop 26.3, Pojav, and mixed builds.
     */
    fun keyPressed(event: KeyEvent): Boolean {
        if (!focused) return false

        // ESC: 有内容先清空, 再失焦 (原版搜索框行为)
        if (event.key == 256) {
            if (query.isNotEmpty()) {
                editBox?.setValue("")
                query = ""
                refresh()
            } else {
                focused = false
            }
            return true
        }

        return runCatching { editBox?.keyPressed(event) ?: false }.getOrDefault(false)
    }

}
