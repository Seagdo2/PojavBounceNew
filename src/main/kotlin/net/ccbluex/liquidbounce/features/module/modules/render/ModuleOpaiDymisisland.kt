/*
 * ModuleOpaiDymisisland —— 「灵动岛」情绪岛 HUD。
 *
 * 源自另一版 PojavBounceNew (Nextgen) 的 ModuleOpaiDymisisland：
 * 屏幕顶部中央一枚胶囊，空闲时显示状态栏（时间/延迟/FPS），
 * 开关模块时向上展开成通知行，并带展开/收起的形状插值。
 *
 * 移植说明（如实说明差异）：
 *  - 原版依赖 Nextgen 那套渲染栈（TtfFont / drawCustomElement / ClientRenderPipelines /
 *    IslandStatus / UiLocalization / ModuleScaffold…），本 fork 是 0.43.0 的另一条线，
 *    没有这些符号。这里改为用本 fork 已有的 GuiGraphicsExtractor + drawRoundedRect 重画，
 *    视觉结构（顶部胶囊 + 展开行 + 主题色 + 缩放）与原版一致，
 *    但字形用 MC 自带字体，动画曲线做了简化（lerp 近似原版的 morph 弹簧）。
 *  - 设置项对齐原版：Theme / Scale / ToggleNotices，另加位置偏移与内容开关。
 */
package net.ccbluex.liquidbounce.features.module.modules.render

import net.ccbluex.liquidbounce.config.types.list.Tagged
import net.ccbluex.liquidbounce.event.events.ModuleToggleEvent
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.ModuleCategories
import net.ccbluex.liquidbounce.render.drawRoundedRect
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.kotlin.EventPriorityConvention
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

object ModuleOpaiDynamicIsland : ClientModule(
    "OpaiDynamicIsland",
    ModuleCategories.RENDER,
    aliases = listOf("Island", "OpaiIsland"),
) {

    // ================================================================== 主题

    private enum class Theme(override val tag: String, val accent: Color4b, val body: Color4b) : Tagged {
        LAVENDER("Lavender", Color4b(0xC9, 0xB6, 0xFF), Color4b(0x14, 0x12, 0x1C, 235)),
        MINT("Mint", Color4b(0x8C, 0xF0, 0xD0), Color4b(0x0F, 0x18, 0x16, 235)),
        CRIMSON("Crimson", Color4b(0xFF, 0x9A, 0xA6), Color4b(0x1A, 0x10, 0x12, 235)),
        MONO("Mono", Color4b(0xE6, 0xE6, 0xE6), Color4b(0x10, 0x10, 0x10, 235)),
    }

    private val theme by enumChoice("Theme", Theme.LAVENDER)
    private val uiScale by float("Scale", 1f, 0.5f..2f)
    private val toggleNotices by boolean("ToggleNotices", true)

    /** 与 HUD 编辑器互通的位置偏移（顶部中央为原点）。 */
    private val offsetX by float("Offset X", 0f, -2000f..2000f)
    private val offsetY by float("Offset Y", 0f, -200f..1200f)

    private val showClock by boolean("Clock", true)
    private val showPing by boolean("Ping", true)
    private val showFps by boolean("FPS", true)

    // ================================================================== 通知队列

    private class Notice(
        val key: String,
        val title: String,
        val detail: String,
        val enabled: Boolean,
        val bornAt: Long,
        val lifeMs: Long = 1600L,
    )

    private val notices = ArrayDeque<Notice>()
    private var shownHeight = 0f
    private val splitRegex = Regex("(?<=[a-z])(?=[A-Z])")

    @Suppress("unused")
    private val toggleHandler = handler<ModuleToggleEvent> { event ->
        if (!toggleNotices || mc.player == null) return@handler
        val label = splitRegex.replace(event.moduleName, " ")
        val notice = Notice(
            key = "module:" + event.moduleName,
            title = "Module Toggled",
            detail = "$label ${if (event.enabled) "Enabled" else "Disabled"}",
            enabled = event.enabled,
            bornAt = System.currentTimeMillis(),
        )
        // 同一模块重复开关：先移除旧行，避免刷屏
        notices.removeAll { it.key == notice.key }
        notices.addLast(notice)
        while (notices.size > MAX_ROWS) notices.removeFirst()
    }

    // ================================================================== 渲染

    @Suppress("unused")
    private val renderHandler = handler<OverlayRenderEvent>(
        priority = EventPriorityConvention.FIRST_PRIORITY,
    ) { event ->
        val player = mc.player ?: return@handler
        val font = mc.font
        val ctx = event.context
        val s = uiScale
        val now = System.currentTimeMillis()

        notices.removeAll { now - it.bornAt > it.lifeMs }

        // ---- 空闲胶囊内容 ----
        val parts = ArrayList<String>(3)
        if (showClock) parts += SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
        if (showPing) parts += "${pingMs()}ms"
        if (showFps) parts += "${mc.fps} FPS"
        if (parts.isEmpty()) parts += player.name.string
        val idleText = parts.joinToString("  ")

        val idleW = (font.width(idleText) + 26) * s
        val idleH = 22f * s

        // ---- 展开行尺寸 ----
        val rowH = 26f * s
        val noticeRows = notices.toList()
        val contentW = noticeRows.maxOfOrNull { (font.width(it.detail) + 46) * s } ?: 0f
        val targetW = max(idleW, contentW)
        val targetH = idleH + noticeRows.size * rowH

        // 形状插值：宽度/高度都缓动，避免开关瞬间"啪"地变化
        val lerpFactor = 0.22f
        shownHeight += (targetH - shownHeight) * lerpFactor
        val w = targetW
        val h = max(idleH, shownHeight)

        val screenW = ctx.guiWidth()
        val left = (screenW - w) * 0.5f + offsetX
        val top = 15f * s + offsetY

        val accent = theme.accent
        val body = theme.body

        // 外壳：一层黑色胶囊 + 主题色描边
        ctx.drawRoundedRect(
            left, top, left + w, top + h,
            minOf(h * 0.5f, 14f * s),
            fillColor = body,
            outlineColor = accent.alpha(70),
            outlineWidth = 1f,
        )

        // ---- 空闲行 ----
        val idleY = top + (idleH - 8f * s) * 0.5f
        ctx.text(font, idleText, (left + 12f * s).toInt(), idleY.toInt(), accent.argb, false)

        // ---- 通知行 ----
        var y = top + idleH
        for ((index, n) in noticeRows.withIndex()) {
            val age = (now - n.bornAt).toFloat()
            val fadeIn = (age / 140f).coerceIn(0f, 1f)
            val fadeOut = ((n.lifeMs - age) / 180f).coerceIn(0f, 1f)
            val alphaMul = minOf(fadeIn, fadeOut)
            if (alphaMul <= 0.02f) continue

            val dot = if (n.enabled) accent else Color4b(0x88, 0x88, 0x88)
            ctx.drawRoundedRect(
                left + 10f * s, y + rowH * 0.5f - 2.5f * s,
                left + 15f * s, y + rowH * 0.5f + 2.5f * s,
                2.5f * s, fillColor = dot.alpha((255 * alphaMul).toInt()),
            )
            ctx.text(
                font, n.title,
                (left + 24f * s).toInt(), (y + 4f * s).toInt(),
                Color4b(0xAA, 0xAA, 0xAA, (255 * alphaMul).toInt()).argb, false,
            )
            ctx.text(
                font, n.detail,
                (left + 24f * s).toInt(), (y + 4f * s + 9).toInt(),
                accent.alpha((255 * alphaMul).toInt()).argb, false,
            )
            y += rowH
            if (index == noticeRows.lastIndex) break
        }
    }

    private fun pingMs(): Int = runCatching {
        val player = mc.player ?: return 0
        val conn = mc.connection ?: return 0
        conn.getPlayerInfo(player.uuid)?.latency ?: 0
    }.getOrDefault(0)

    private const val MAX_ROWS = 3

    // ================================================================== HUD 编辑器接口

    /** 空闲态胶囊尺寸（编辑器预览框）。 */
    fun previewSize(): FloatArray {
        val font = mc.font
        val parts = ArrayList<String>(3)
        if (showClock) parts += "00:00"
        if (showPing) parts += "00ms"
        if (showFps) parts += "000 FPS"
        if (parts.isEmpty()) parts += "Island"
        val idleW = (font.width(parts.joinToString("  ")) + 26) * uiScale
        return floatArrayOf(max(90f, idleW), 22f * uiScale)
    }

    fun previewScale(): Float = uiScale

    fun applyPreviewScale(scale: Float) {
        get().firstOrNull { it.name == "Scale" }?.let { v ->
            @Suppress("UNCHECKED_CAST")
            (v as? net.ccbluex.liquidbounce.config.types.RangedValue<Float>)?.set(scale.coerceIn(0.5f, 2f))
        }
    }

    fun previewOffsets(): FloatArray = floatArrayOf(offsetX, offsetY)

    fun applyPreviewOffsets(dxFromCenter: Float, y: Float) {
        get().firstOrNull { it.name == "Offset X" }?.let { v ->
            @Suppress("UNCHECKED_CAST")
            (v as? net.ccbluex.liquidbounce.config.types.RangedValue<Float>)?.set(dxFromCenter.coerceIn(-2000f, 2000f))
        }
        get().firstOrNull { it.name == "Offset Y" }?.let { v ->
            @Suppress("UNCHECKED_CAST")
            (v as? net.ccbluex.liquidbounce.config.types.RangedValue<Float>)?.set(y.coerceIn(-200f, 1200f))
        }
    }

    fun previewRadius(): Float = 9f
}