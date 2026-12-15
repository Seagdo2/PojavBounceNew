/*
 * This file is part of LiquidBounce (https://github.com/LiquidBounce)
 *
 * Native port of ClickGui.svelte: no dimmed backdrop (the game world stays
 * fully visible behind the panels, exactly like the web overlay), one
 * independently draggable+collapsible NativePanel per ModuleCategory, plus
 * a floating, centered NativeSearchBar on top of everything.
 *
 * Wired to the real ModuleClickGui (features/module/modules/render/
 * ModuleClickGui.kt) rather than inventing separate settings: `Scale`
 * drives the pose scale applied here, `SearchBarAutoFocus` decides whether
 * the search pill grabs focus on open, `PanelHeight` caps how tall each
 * panel's module list gets before scrolling, and `Snapping` (enabled +
 * GridSize) is read by NativePanel on drag-release. See that file for where
 * this screen is actually opened from.
 *
 * Layout (panel positions, collapse/scroll state, expanded modules) is now
 * persisted across games via ClickGuiLayoutStore - restored in init() and
 * saved in removed(), so reopening the GUI brings everything back where it
 * was left. The module's own settings are persisted by ConfigSystem.
 */
package net.ccbluex.liquidbounce.render.clickgui

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleManager
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleClickGui
import net.ccbluex.liquidbounce.render.clickgui.widget.NativePanel
import net.ccbluex.liquidbounce.render.clickgui.widget.NativeSearchBar
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

// ======== 【NEW】模式按钮 / HUD 编辑器配色 ========
/** 半透明黑色按钮底 */
private val MODE_BTN_BG = 0x66000000.toInt()
/** 未选中描边 (淡) */
private val MODE_BTN_BORDER = 0x50FFFFFF.toInt()
/** 悬停描边 (亮) */
private val MODE_BTN_HOVER_BORDER = 0x99FFFFFF.toInt()
/** 选中态: 天蓝色 */
private val MODE_BTN_SELECTED = 0xFF4FC3F7.toInt()

class NativeClickGuiScreen : Screen(Component.literal("LiquidBounce")) {

    private val panels = mutableListOf<NativePanel>()
    private val searchBar = NativeSearchBar({ ModuleManager }, ::locateModule)
    private var activePanel: NativePanel? = null

    // ------------------------------------------------------------ 【NEW】模式切换 (ClickGui / Edit)
    private enum class Mode { MODULES, HUD_EDIT }

    private var mode = Mode.MODULES
    private var draggingHud: HudElement? = null
    private var resizingHud = false
    private val modeButtonW = 84
    private val modeButtonH = 22
    private val modeButtonGap = 6

    /** 模块描述缓存: name → zh_cn.json 的 description 文本 (I18n 查询有开销, 缓存) */
    private val descriptionCache = HashMap<String, String>(256)

    private fun modeButtons(): List<Pair<String, Mode>> =
        listOf("ClickGui" to Mode.MODULES, "Edit" to Mode.HUD_EDIT)

    private fun modeButtonRect(i: Int, logicalH: Int): IntArray {
        val x = 8
        val totalH = modeButtons().size * modeButtonH + (modeButtons().size - 1) * modeButtonGap
        val y = (logicalH - totalH) / 2 + i * (modeButtonH + modeButtonGap)
        return intArrayOf(x, y, modeButtonW, modeButtonH)
    }

    /** Visible area (real size / scale) seen on the previous frame, used to detect
     * when Scale changes it so panels can be pulled back inside. */
    private var lastLogicalW = 0
    private var lastLogicalH = 0

    /** [ModuleClickGui.isInSearchBar] reads this to suppress keybinds while typing,
     * exactly like it previously checked the browser screen's own text-focus state. */
    fun isSearchFocused(): Boolean = searchBar.focused

    /**
     * The user-facing Scale setting is coerced to 0.5-1 here. coerceIn clamps
     * finite values, but a corrupt/NaN persisted Scale would slip straight
     * through it (NaN comparisons are false) and then poison every coordinate
     * computed below - feeding NaN into the pose matrix, the scissor rect and
     * every draw call, which is exactly what crashed the GUI when Scale was
     * touched. Falling back to 1f on any non-finite value is what stops that.
     */
    private fun scale(): Float {
        val raw = ModuleClickGui.scale.coerceIn(0.5f, 1f)
        return if (raw.isFinite() && raw > 0f) raw else 1f
    }

    /** Converts a real mouse position into this screen's logical (pre-scale)
     * coordinate space, since every widget below still thinks in unscaled px. */
    private fun toLogical(v: Double, s: Float): Int = (v / s).toInt()

    /** Right-clicking a search result lands here: find whichever panel holds
     * [module] (by scanning its rows, not just its category, since that's
     * what NativePanel.scrollToModule needs anyway), scroll/expand/highlight
     * it there, and bring that panel to the front so it isn't hidden behind
     * another one. */
    private fun locateModule(module: ClientModule) {
        val panel = panels.find { p -> p.rows.any { it.module === module } } ?: return
        panel.scrollToModule(module)
        panels.remove(panel)
        panels.add(panel)
    }

    override fun init() {
        super.init()
        HudEditor.init()
        ScoreboardOffset.load()
        if (panels.isEmpty()) {
            buildPanels()
            restoreLayout()
        }
        // 【FIX 手机端】打开 ClickGUI 默认不聚焦搜索框, 避免直接呼出输入法;
        // 需要搜索时点击搜索框即可 (EditBox 获得焦点后输入法才弹出)。
        searchBar.initBox()
        searchBar.focused = false
    }

    private fun buildPanels() {
        val grouped = ModuleManager.groupBy { it.category }
        val marginX = 12
        val marginY = 40
        val gapX = 10
        val gapY = 10
        var tallestInRow = 0
        var cursorX = marginX
        var cursorY = marginY
        val logicalWidth = (width / scale()).toInt().takeIf { it > 0 } ?: 1280

        for ((category, modules) in grouped) {
            val panel = NativePanel(category, modules, cursorX, cursorY)
            panels += panel

            val h = NativePanel.HEADER_HEIGHT + 40 // rough estimate before first layout pass
            tallestInRow = maxOf(tallestInRow, h)
            cursorX += NativePanel.WIDTH + gapX
            if (cursorX + NativePanel.WIDTH > logicalWidth) {
                cursorX = marginX
                cursorY += tallestInRow + gapY
                tallestInRow = 0
            }
        }
    }

    override fun extractRenderState(gfx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (width <= 0 || height <= 0) return
        val s = scale()
        val lmx = (mouseX / s).toInt()
        val lmy = (mouseY / s).toInt()
        val lw = (width / s).toInt()
        val lh = (height / s).toInt()
        // When the visible area in logical units shrinks (Scale moved toward 1),
        // panels placed past the new edge are pulled back inside. Otherwise they
        // would sit outside the usable area and their rows would not render.
        if (lw != lastLogicalW || lh != lastLogicalH) {
            if (lastLogicalW > 0) for (panel in panels) panel.clampToScreen(lw, lh)
            lastLogicalW = lw
            lastLogicalH = lh
        }

        // pushMatrix/popMatrix is wrapped in try/finally (the project's own
        // `withPush` does the same) so an exception thrown inside a panel's
        // render can never leave the pose stack pushed - which would otherwise
        // corrupt every screen rendered afterwards. This is what makes Scale
        // safe rather than crash-prone: a geometry/value that a sub-render
        // chokes on now restores the matrix instead of taking the GUI down.
        // 【NEW】整屏 alpha=60 黑色遮罩: 把游戏画面压暗一层, 避免 ClickGUI 与游戏画面
        // 过度混合; 只画一层填充, 帧率开销可忽略。
        gfx.fill(0, 0, width, height, net.minecraft.util.ARGB.color(60, 0, 0, 0))
        // 【NEW】每帧重置悬停状态 (无分配)
        ClickGuiHover.beginFrame()

        gfx.pose().pushMatrix()
        try {
            gfx.pose().scale(s, s)

            if (mode == Mode.MODULES) {
                // deliberately no dimmed backdrop / super.extractRenderState() background fill -
                // the whole point of this screen is that the game stays visible
                for (panel in panels) {
                    panel.render(gfx, lmx, lmy, s, lw, lh)
                }
                searchBar.render(gfx, (width / s).toInt(), lmx, lmy)
                // 【NEW】悬停模块 → 屏幕正下方底部显示 zh_cn.json 描述
                renderDescriptionTooltip(gfx, lw, lh)
            } else {
                // 【NEW】HUD 编辑界面: 拖动 ArrayList / Notifications / DynamicIsland /
                // Watermark / Scoreboard 的预览框
                renderHudEditor(gfx, lmx, lmy, lw, lh)
            }

            // 【NEW】最左侧中部: ClickGui / Edit 切换按钮 (两种模式下都显示, 方便切回)
            renderModeButtons(gfx, lmx, lmy, lw, lh)
        } finally {
            gfx.pose().popMatrix()
        }
    }

    // ------------------------------------------------------------ 【NEW】模式按钮

    private fun renderModeButtons(gfx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, lw: Int, lh: Int) {
        val font = Minecraft.getInstance().font
        val selectedColor = MODE_BTN_SELECTED // 天蓝色
        for ((index, entry) in modeButtons().withIndex()) {
            val (title, target) = entry
            val r = modeButtonRect(index, lh)
            val hovered = mouseX in r[0]..(r[0] + r[2]) && mouseY in r[1]..(r[1] + r[3])
            val selected = mode == target
            // 半透明黑色圆角底; 选中的亮 + 天蓝色描边
            GuiRender2D.fillRoundedRect(
                gfx, r[0], r[1], r[2], r[3], 6,
                if (selected) ClickGuiPalette.withAlpha(selectedColor, 70) else MODE_BTN_BG,
            )
            GuiRender2D.strokeRoundedRect(
                gfx, r[0], r[1], r[2], r[3], 6, 1,
                if (selected) selectedColor else if (hovered) MODE_BTN_HOVER_BORDER else MODE_BTN_BORDER,
            )
            val tw = font.width(title)
            gfx.text(
                font, title,
                r[0] + (r[2] - tw) / 2,
                r[1] + (r[3] - font.lineHeight) / 2,
                if (selected) selectedColor else ClickGuiPalette.TEXT,
                false,
            )
        }
    }

    private fun hitModeButton(mx: Int, my: Int, lh: Int): Mode? {
        for ((index, entry) in modeButtons().withIndex()) {
            val r = modeButtonRect(index, lh)
            if (mx in r[0]..(r[0] + r[2]) && my in r[1]..(r[1] + r[3])) return entry.second
        }
        return null
    }

    // ------------------------------------------------------------ 【NEW】HUD 编辑器

    private fun renderHudEditor(gfx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, lw: Int, lh: Int) {
        val font = Minecraft.getInstance().font
        for (element in HudEditor.elements) {
            val rect = element.anchor(lw, lh)
            val x = rect[0].toInt(); val y = rect[1].toInt()
            val w = rect[2].toInt(); val h = rect[3].toInt()
            val dragging = draggingHud === element
            val hovered = mouseX in x..(x + w) && mouseY in y..(y + h)
            // 预览框: 半透明黑底 + 圆角 (与 ClickGUI 一致), 选中/悬停天蓝色描边
            //
            // 【FIX 边框过大 / 不贴合】圆角改成按元素自己的模块圆角走
            // (通知 5px、灵动岛 12px、目标 HUD 8px……)，尺寸由各模块 previewSize() 提供，
            // 跟着模块的 Scale / 行数 / 文本宽度实时变，不再是一刀切的固定像素。
            val radius = (element.radius?.invoke() ?: 6f)
                .coerceIn(0f, minOf(w, h) * 0.5f)
                .toInt()
            GuiRender2D.fillRoundedRect(gfx, x, y, w, h, radius, MODE_BTN_BG)
            GuiRender2D.strokeRoundedRect(
                gfx, x, y, w, h, radius, if (dragging) 2 else 1,
                if (dragging || hovered) MODE_BTN_SELECTED else MODE_BTN_BORDER,
            )
            gfx.text(font, element.label, x + 8, y + 6, MODE_BTN_SELECTED, false)
            val hint = if (element.scale != null) "\u00A77拖动移动 · 拖边框缩放" else "\u00A77拖动移动"
            gfx.text(font, hint, x + 8, y + h - 14, 0xFFAAAAAA.toInt(), false)
            // 右下角缩放手柄
            if (element.scale != null) {
                GuiRender2D.fillRoundedRect(gfx, x + w - 10, y + h - 10, 8, 8, 2, MODE_BTN_SELECTED)
            }
        }
    }

    // ------------------------------------------------------------ 【NEW】底部模块描述

    /**
     * 【FIX】zh_cn.json 的模块描述键与 module.name 大小写并不总是一致
     * (如 ESP / aimbot / airJump), 依次尝试各种变体, 命中即返回。
     */
    private fun resolveDescription(name: String): String? =
        ClickGuiDescription.describe(name)


    private fun renderDescriptionTooltip(gfx: GuiGraphicsExtractor, lw: Int, lh: Int) {
        val module = ClickGuiHover.hoveredModule ?: return
        val description = descriptionCache.getOrPut(module.name) { resolveDescription(module.name) ?: "" }
        if (description.isEmpty()) return
        val font = Minecraft.getInstance().font
        val textW = font.width(description)
        val x = (lw - textW) / 2
        val y = lh - font.lineHeight - 6
        // 背景半透明黑, 保证可读性
        GuiRender2D.fillRoundedRect(gfx, x - 6, y - 3, textW + 12, font.lineHeight + 6, 4, ClickGuiPalette.DESCRIPTION_BG)
        gfx.text(font, description, x, y, ClickGuiPalette.TEXT, false)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val s = scale()
        val mx = toLogical(event.x, s)
        val my = toLogical(event.y, s)
        val button = event.buttonInfo.button
        val logicalWidth = (width / s).toInt()
        val logicalHeight = (height / s).toInt()

        // 【NEW】Bind 监听中: 非左键的鼠标点击 → 绑定为鼠标键
        ClickGuiHover.activeBindRow?.let { row ->
            if (row.isFocused() && button != 0 && row.captureMouseButton(button)) return true
        }

        if (searchBar.mouseClicked(logicalWidth, mx, my, button)) return true

        // 【NEW】模式切换按钮 (ClickGui / Edit)
        hitModeButton(mx, my, logicalHeight)?.let {
            mode = it
            draggingHud = null
            return true
        }

        // 【NEW】HUD 编辑模式: 边框=缩放, 内部=拖动
        if (mode == Mode.HUD_EDIT) {
            val border = 5
            for (element in HudEditor.elements) {
                val r = element.anchor(logicalWidth, logicalHeight)
                val x = r[0].toInt(); val y = r[1].toInt()
                val w = r[2].toInt(); val h = r[3].toInt()
                if (mx in x..(x + w) && my in y..(y + h)) {
                    draggingHud = element
                    element.dragOffX = (mx - r[0]).toFloat()
                    element.dragOffY = (my - r[1]).toFloat()
                    // 命中边缘 → 进入等比缩放模式
                    val onBorder = mx <= x + border || mx >= x + w - border ||
                        my <= y + border || my >= y + h - border
                    if (onBorder && element.scale != null && element.applyScale != null) {
                        element.resizeStartW = r[2]
                        element.resizeStartScale = element.scale.invoke()
                        resizingHud = true
                    } else {
                        resizingHud = false
                    }
                    return true
                }
            }
            return true // 编辑模式下点击空白处不透传给面板
        }

        // topmost (last-rendered) panel gets first refusal, then bring it to front
        for (panel in panels.asReversed()) {
            if (panel.mouseClicked(mx, my, button)) {
                activePanel = panel
                panels.remove(panel)
                panels.add(panel)
                return true
            }
        }
        return super.mouseClicked(event, doubleClick)
    }

    override fun mouseDragged(event: MouseButtonEvent, dx: Double, dy: Double): Boolean {
        val s = scale()
        val mx = toLogical(event.x, s)
        val my = toLogical(event.y, s)
        val button = event.buttonInfo.button

        // 【NEW】HUD 编辑拖拽: 拖到哪存哪 (onDrag 内部写回模块设置并持久化)
        if (mode == Mode.HUD_EDIT) {
            draggingHud?.let { element ->
                val logicalWidth = (width / s).toInt()
                val logicalHeight = (height / s).toInt()
                if (resizingHud) {
                    // 【NEW】边框拖动 → 等比缩放 (宽高比不变, 由模块的缩放设置决定)
                    val r = element.anchor(logicalWidth, logicalHeight)
                    val curW = (mx - r[0]).toFloat().coerceAtLeast(24f)
                    val ratio = (curW / element.resizeStartW.coerceAtLeast(1f))
                    element.applyScale?.invoke(element.resizeStartScale * ratio)
                } else {
                    val x = (mx - element.dragOffX).toInt().coerceIn(0, (logicalWidth - 60).coerceAtLeast(0))
                    val y = (my - element.dragOffY).toInt().coerceIn(0, (logicalHeight - 24).coerceAtLeast(0))
                    element.onDrag(x, y, 0, 0, logicalWidth, logicalHeight)
                }
                return true
            }
            return true
        }

        activePanel?.let { if (it.mouseDragged(mx, my, button, dx / s, dy / s)) return true }
        for (panel in panels.asReversed()) {
            if (panel.mouseDragged(mx, my, button, dx / s, dy / s)) return true
        }
        return super.mouseDragged(event, dx, dy)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        val s = scale()
        val button = event.buttonInfo.button

        // 【NEW】结束 HUD 拖拽 (位置已在 onDrag 中保存)
        if (draggingHud != null) {
            draggingHud = null
            resizingHud = false
            return true
        }

        activePanel = null
        var consumed = false
        for (panel in panels) {
            if (panel.mouseReleased(toLogical(event.x, s), toLogical(event.y, s), button)) consumed = true
        }
        return consumed || super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val s = scale()
        val mx = toLogical(mouseX, s)
        val my = toLogical(mouseY, s)
        for (panel in panels.asReversed()) {
            if (panel.mouseScrolled(mx, my, scrollY)) return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun charTyped(event: CharacterEvent): Boolean {
        // 【FIX 输入法】搜索框获得焦点时, 字符事件交给原版 EditBox 处理
        if (searchBar.focused) {
            if (searchBar.charTyped(event)) return true
        }
        // Prefer codepointAsString for full Unicode; fall back to single char.
        val text = try {
            event.codepointAsString()
        } catch (_: Throwable) {
            val cp = event.codepoint
            if (cp in 0..0xFFFF) cp.toChar().toString() else ""
        }
        if (text.isEmpty()) return super.charTyped(event)
        var handled = false
        for (ch in text) {
            if (panels.any { it.charTyped(ch) }) handled = true
        }
        return handled || super.charTyped(event)
    }

    /**
     * 【FIX】Android IME 支持: 输入法在提交前发送 preedit (组合文本) 而非 textInput。
     * MC 26.3 PreeditEvent: (String fullText, int caretPosition, List<String> blocks, int focusedBlock)
     * 我们取 fullText 转发给搜索栏。
     */
    override fun keyPressed(event: KeyEvent): Boolean {
        // KeyEvent: key = InputConstants scancode (SDL on 26.3), keycode = platform code
        val key = event.key
        // 【NEW】Bind 监听: 任意按键 → 绑定到模块 (优先级最高)
        ClickGuiHover.activeBindRow?.takeIf { it.isFocused() }?.let { row ->
            if (row.keyPressed(key)) {
                ClickGuiHover.clearBindListen(row)
                return true
            }
        }
        // 【FIX 输入法】搜索框获得焦点 → 按键优先交给原版 EditBox 管线
        if (searchBar.focused) {
            if (searchBar.keyPressed(event)) return true
        }
        if (panels.any { it.keyPressed(key) }) return true
        return super.keyPressed(event)
    }

    /** The game keeps rendering/ticking behind the GUI (it's an overlay, not
     * a menu that pauses the world) - matches the web ClickGUI's behaviour. */
    override fun isPauseScreen(): Boolean = false

    // --------------------------------------------------------- layout I/O

    /**
     * Persist the whole layout when the screen is removed (ESC, world change,
     * any setScreen(...) that replaces us). The module's own settings are
     * saved by ConfigSystem; this covers the session-only bits - panel
     * positions, collapse/scroll state, and which modules' settings were left
     * expanded. Wrapped so a failure to save never crashes the game.
     */
    override fun removed() {
        super.removed()
        saveLayout()
        // 【NEW】计分板偏移持久化 (HUD 编辑器拖拽的结果, 退出 ClickGUI 即生效)
        ScoreboardOffset.save()
    }

    private fun restoreLayout() {
        val saved = ClickGuiLayoutStore.load()
        if (saved.isEmpty()) return
        for (panel in panels) {
            panel.restore(saved[panel.category.tag])
        }
        // keep at least the header of every panel reachable even if the
        // saved positions came from a different resolution than this one
        val sw = (width / scale()).toInt().coerceAtLeast(1)
        val sh = (height / scale()).toInt().coerceAtLeast(1)
        for (panel in panels) {
            panel.clampToScreen(sw, sh)
        }
    }

    private fun saveLayout() {
        val layout = panels.associate { it.category.tag to it.snapshot() }
        ClickGuiLayoutStore.save(layout)
    }
}
