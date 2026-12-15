/*
 * ModuleScoreboard —— 计分板样式自定义。
 *
 * 26.3 原版侧栏由 net.minecraft.client.gui.Hud#displayScoreboardSidebar 直接画
 * 「矩形底 + 文本」，样式完全写死。这里在 Mixin 里把该方法整段接管（cancel），
 * 用客户端的 2D 管线自己画一遍：圆角、背景色、透明度全部可调，
 * 圆角与配色默认直接取自 ClickGUI 调色板，视觉上跟界面是一套。
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.ccbluex.liquidbounce.render.drawRoundedRect
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.render.clickgui.ClickGuiPalette
import net.ccbluex.liquidbounce.render.clickgui.ScoreboardOffset
import net.ccbluex.liquidbounce.utils.client.mc
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.scores.Objective
import kotlin.math.max

object ModuleScoreboard : ClientModule(
    "Scoreboard",
    ModuleCategories.RENDER,
    aliases = listOf("SBStyle", "ScoreboardStyle"),
) {

    /** 圆角半径，语义与 ClickGUI 的 Radius 一致（0 = 直角）。 */
    private val cornerRadius by float("Radius", 6f, 0f..16f)

    /** 背景色直接跟随 ClickGUI 调色板的面板底色，改主题就跟着变。 */
    private val useTheme by boolean("Use ClickGUI Theme", true)

    /** 关闭主题跟随时用的自定义底色。 */
    private val customBg by color("Background Color", Color4b(0, 0, 0, 255))

    private val bgOpacity by int("Background Opacity", 110, 0..100)

    /** 文字色；同样可选跟随主题（TEXT）。 */
    private val useThemeText by boolean("Use Theme Text", true)
    private val customText by color("Text Color", Color4b(255, 255, 255, 255))

    /** 行高之外的内边距，越大卡片越胖。 */
    private val padding by int("Padding", 3, 0..8)

    /** 画不画数字（有些服的数字没意义）。 */
    private val showNumbers by boolean("Show Numbers", true)

    /** 表头（objective 名字）。 */
    private val showTitle by boolean("Show Title", true)

    private val textShadow by boolean("Text Shadow", true)

    /** 缓存上一帧的尺寸，供 HUD 编辑器复用，避免两处算法不一致。 */
    @JvmStatic
    var lastWidth: Float = 0f
        private set

    @JvmStatic
    var lastHeight: Float = 0f
        private set

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        // 每 tick 轻量刷新一次尺寸，编辑界面即使没渲染 HUD 也能拿到合理数值
        runCatching {
            val level = mc.level ?: return@handler
            val objective = level.scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR)
                ?: return@handler
            measure(objective)
        }
    }

    // ------------------------------------------------------------------ 尺寸

    private class Metrics(val width: Float, val height: Float, val rows: List<String>, val titleWidth: Float)

    private fun measure(objective: Objective): Metrics {
        val font = mc.font
        val entries = mc.level?.scoreboard?.listPlayerScores(objective)?.filter { !it.isHidden }.orEmpty()
        val rows = entries.map { e ->
            if (showNumbers) (e.display()?.string ?: "") else (e.ownerName()?.string ?: "")
        }
        val header = objective.displayName
        val titleW = if (showTitle && header != null) font.width(header.string) else 0
        val maxRow = rows.maxOfOrNull { font.width(it) } ?: 0
        val w = max(titleW, maxRow) + 10 + padding * 2
        val h = ((if (showTitle) 1 else 0) + rows.size) * 9 + padding * 2 + 4
        lastWidth = w.toFloat()
        lastHeight = h.toFloat()
        return Metrics(w.toFloat(), h.toFloat(), rows, titleW.toFloat())
    }

    /** HUD 编辑器用：当前侧栏真实尺寸（没有侧栏就给个保守值）。 */
    @JvmStatic
    fun previewSize(): FloatArray {
        val level = mc.level ?: return floatArrayOf(120f, 42f)
        return runCatching {
            val objective = level.scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR)
                ?: return floatArrayOf(120f, 42f)
            val m = measure(objective)
            floatArrayOf(m.width.coerceIn(40f, 400f), m.height.coerceIn(16f, 400f))
        }.getOrDefault(floatArrayOf(120f, 42f))
    }

    // ------------------------------------------------------------------ 渲染

    /** Mixin 入口：模块开着就接管原版渲染。 */
    fun shouldOverride(): Boolean = enabled

    /**
     * 自绘侧栏。位置沿用原版的右侧锚点 + [ScoreboardOffset] 的拖拽偏移，
     * 这样 HUD 编辑器里的位置与显示完全一致。
     */
    fun renderSidebar(graphics: GuiGraphicsExtractor, objective: Objective) {
        val metrics = runCatching { measure(objective) }.getOrNull() ?: return
        val font = mc.font
        val screenW = graphics.guiWidth()
        val screenH = graphics.guiHeight()

        val w = metrics.width
        val h = metrics.height
        val left = screenW - w - 4f + ScoreboardOffset.dx
        val top = (screenH - h) * 0.5f + ScoreboardOffset.dy

        val bg = if (useTheme) {
            Color4b(ClickGuiPalette.PANEL_BODY_BG).alpha(bgOpacity * 255 / 100)
        } else {
            customBg.alpha(bgOpacity * 255 / 100)
        }
        val fg = if (useThemeText) Color4b(ClickGuiPalette.TEXT) else customText

        // 圆角底：半径跟 ClickGUI 的 Radius 同一套语义
        graphics.drawRoundedRect(
            left, top, left + w, top + h,
            cornerRadius.coerceAtMost(minOf(w, h) * 0.5f),
            fillColor = bg,
        )

        var y = top + padding + 2f
        if (showTitle) {
            val title = objective.displayName?.string ?: ""
            val tw = font.width(title)
            graphics.text(
                font, title,
                (left + (w - tw) * 0.5f).toInt(), y.toInt(),
                fg.argb, textShadow,
            )
            y += 9f
        }
        for (row in metrics.rows) {
            val rw = font.width(row)
            graphics.text(
                font, row,
                (left + w - rw - 4f - padding).toInt(), y.toInt(),
                fg.argb, textShadow,
            )
            y += 9f
        }
    }

    /** 供 HUD 编辑器读取当前圆角，让预览框跟实际样式一致。 */
    @JvmStatic
    fun previewRadius(): Float = cornerRadius
}