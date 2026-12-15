package net.ccbluex.liquidbounce.render.clickgui

import com.google.gson.JsonObject
import net.ccbluex.liquidbounce.config.ConfigSystem
import net.ccbluex.liquidbounce.config.gson.fileGson
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleArrayList
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleArmorDurability
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleOpaiDynamicIsland
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleInfoRender
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleKeybindsHud
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleLogo
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleScoreboard
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleSolsticeModernTargetInfo
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleSolsticeNotification
import net.ccbluex.liquidbounce.features.module.modules.render.ModuleSolsticeWatermark
import net.ccbluex.liquidbounce.utils.client.logger
import net.ccbluex.liquidbounce.utils.client.mc
import java.io.File

/**
 * 【NEW】HUD 编辑器: 计分板 (原版 scoreboard) 的自定义位置。
 * 参考 26.3 源码 net.minecraft.client.gui.Hud#displayScoreboardSidebar 的
 * 右侧竖排锚点, 由 MixinHudScoreboard 在渲染前对 pose 做平移实现。
 */
object ScoreboardOffset {
    var dx: Float = 0f
    var dy: Float = 0f

    fun apply(dxNew: Float, dyNew: Float) {
        dx = dxNew
        dy = dyNew
        save()
    }

    fun load() {
        runCatching {
            val f = File(ConfigSystem.rootFolder, "hud/scoreboard.json")
            if (f.isFile) {
                val o = fileGson.fromJson(f.readText(), JsonObject::class.java)
                dx = o.get("dx")?.asFloat ?: 0f
                dy = o.get("dy")?.asFloat ?: 0f
            }
        }.onFailure { logger.warn("Failed to load scoreboard offset: ${it.message}") }
    }

    fun save() {
        runCatching {
            val dir = File(ConfigSystem.rootFolder, "hud")
            if (!dir.isDirectory) dir.mkdirs()
            val o = JsonObject()
            o.addProperty("dx", dx)
            o.addProperty("dy", dy)
            File(dir, "scoreboard.json").writeText(fileGson.toJson(o))
        }.onFailure { logger.warn("Failed to save scoreboard offset: ${it.message}") }
    }
}

/**
 * 【FIX 计分板边框过大】按真实侧栏内容算尺寸。
 *
 * <p>之前编辑器里给计分板写死 150×110，而生存服侧栏通常只有 4~6 行（≈58~76 高），
 * 于是框比实际计分板大出一圈、拖拽命中区也不对。这里直接读服务端下发的侧栏：
 * 行数 × 9px + 表头，宽度取最长一行。
 *
 * <p>锚点保持"旧框的中心"不变（右侧 75px、垂直 0.35H+55），这样已经拖好的位置不会跳。
 */
object ScoreboardSizer {

    const val OLD_W = 150f
    const val OLD_H = 110f

    fun size(): FloatArray {
        val fallback = floatArrayOf(OLD_W, OLD_H)
        val level = mc.level ?: return fallback
        return runCatching {
            val scoreboard = level.scoreboard
            val objective = scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR)
                ?: return fallback
            val entries = scoreboard.listPlayerScores(objective).filter { !it.isHidden }
            val font = mc.font
            val header = objective.displayName
            val headerW = if (header != null) font.width(header.string) else 0
            val maxLineW = entries.maxOfOrNull { font.width(it.display()?.string ?: "") } ?: 0
            val w = (maxOf(headerW, maxLineW) + 22).toFloat().coerceIn(60f, 320f)
            val h = ((entries.size + 1) * 9 + 12).toFloat().coerceIn(24f, 320f)
            floatArrayOf(w, h)
        }.getOrDefault(fallback)
    }

    /** 旧框中心（不随尺寸变化的锚点），保证历史 dx/dy 仍然对得上。 */
    fun anchorCenter(screenW: Int, screenH: Int): FloatArray =
        floatArrayOf(screenW - OLD_W * 0.5f, screenH * 0.35f + OLD_H * 0.5f)
}

/**
 * 【NEW】HUD 编辑器可拖拽/缩放元素。
 *
 * - [anchor]: 当前预览框 [x, y, w, h] (logical 坐标, 读模块实时设置)
 * - [onDrag]: 拖动内部 → 写回位置
 * - [scale] / [applyScale]: 拖动边框 → 等比缩放 (字体/UI 缩放设置)
 * - [baseW]/[baseH]: 缩放基准尺寸 (scale=1 时的近似预览框大小)
 */
class HudElement(
    val label: String,
    val baseW: Float,
    val baseH: Float,
    val anchor: (screenW: Int, screenH: Int) -> FloatArray,
    val onDrag: (x: Int, y: Int, w: Int, h: Int, screenW: Int, screenH: Int) -> Unit,
    val scale: (() -> Float)? = null,
    val applyScale: ((Float) -> Unit)? = null,
    /** 【NEW】预览框圆角：尽量贴合模块自身卡片圆角，没有就用 6。 */
    val radius: (() -> Float)? = null,
) {
    var dragOffX = 0f
    var dragOffY = 0f
    /** 缩放拖拽起点 */
    var resizeStartW = 0f
    var resizeStartScale = 1f
}

object HudEditor {

    lateinit var elements: List<HudElement>

    fun init() {
        if (::elements.isInitialized) return
        elements = listOf(
            HudElement(
                label = "ArrayList", baseW = 150f, baseH = 90f,
                anchor = { w, h ->
                    floatArrayOf(ModuleArrayList.currentPreviewX(w), ModuleArrayList.currentPreviewY(h),
                        ModuleArrayList.previewWidth(), ModuleArrayList.previewHeight())
                },
                onDrag = { x, y, _, _, w, h -> ModuleArrayList.applyPreviewDrag(x, y, w, h) },
                scale = { ModuleArrayList.previewScale() },
                applyScale = { s -> ModuleArrayList.applyPreviewScale(s) },
            ),
            HudElement(
                label = "Notifications", baseW = 220f, baseH = 110f,
                anchor = { w, h ->
                    val p = ModuleSolsticeNotification.previewPos(w, h)
                    val size = ModuleSolsticeNotification.previewSize()
                    floatArrayOf(p[0], p[1], size[0], size[1])
                },
                radius = { 5f },
                onDrag = { x, y, _, _, _, _ -> ModuleSolsticeNotification.applyPreviewDrag(x, y) },
                scale = { ModuleSolsticeNotification.previewScale() },
                applyScale = { s -> ModuleSolsticeNotification.applyPreviewScale(s) },
            ),
            HudElement(
                label = "OpaiDynamicIsland", baseW = 200f, baseH = 40f,
                anchor = { w, _ ->
                    val off = ModuleOpaiDynamicIsland.previewOffsets()
                    val size = ModuleOpaiDynamicIsland.previewSize()
                    floatArrayOf((w - size[0]) * 0.5f + off[0], off[1].coerceAtLeast(0f), size[0], size[1])
                },
                onDrag = { x, y, _, _, sw, _ ->
                    val size = ModuleOpaiDynamicIsland.previewSize()
                    ModuleOpaiDynamicIsland.applyPreviewOffsets(x + size[0] * 0.5f - sw * 0.5f, y.toFloat())
                },
                radius = { 12f },
                scale = { ModuleOpaiDynamicIsland.previewScale() },
                applyScale = { s -> ModuleOpaiDynamicIsland.applyPreviewScale(s) },
            ),
            HudElement(
                label = "Watermark", baseW = 170f, baseH = 30f,
                anchor = { _, _ ->
                    val p = ModuleSolsticeWatermark.previewPos()
                    val size = ModuleSolsticeWatermark.previewSize()
                    floatArrayOf(p[0], p[1], size[0], size[1])
                },
                radius = { 3f },
                onDrag = { x, y, _, _, _, _ -> ModuleSolsticeWatermark.applyPreviewDrag(x, y) },
                scale = { ModuleSolsticeWatermark.previewScale() },
                applyScale = { s -> ModuleSolsticeWatermark.applyPreviewScale(s) },
            ),
            HudElement(
                label = "ModernTargetHUD", baseW = 190f, baseH = 80f,
                anchor = { _, _ ->
                    val p = ModuleSolsticeModernTargetInfo.previewPos()
                    val size = ModuleSolsticeModernTargetInfo.previewSize()
                    floatArrayOf(p[0], p[1], size[0], size[1])
                },
                radius = { 8f },
                onDrag = { x, y, _, _, _, _ -> ModuleSolsticeModernTargetInfo.applyPreviewDrag(x, y) },
                scale = { ModuleSolsticeModernTargetInfo.previewScale() },
                applyScale = { s -> ModuleSolsticeModernTargetInfo.applyPreviewScale(s) },
            ),
            HudElement(
                label = "Scoreboard", baseW = 150f, baseH = 110f,
                anchor = { w, h ->
                    // 与 ModuleScoreboard#renderSidebar 完全同一套几何：
                    // 右缘留 4px、垂直居中，尺寸取真实侧栏内容。框 = 实际画出来的卡片。
                    val s = ModuleScoreboard.previewSize()
                    floatArrayOf(
                        w - s[0] - 4f + ScoreboardOffset.dx,
                        (h - s[1]) * 0.5f + ScoreboardOffset.dy,
                        s[0], s[1],
                    )
                },
                onDrag = { x, y, _, _, sw, sh ->
                    val s = ModuleScoreboard.previewSize()
                    ScoreboardOffset.apply(
                        (x - (sw - s[0] - 4f)).coerceIn(-sw.toFloat(), sw.toFloat()),
                        (y - (sh - s[1]) * 0.5f).coerceIn(-sh.toFloat(), sh.toFloat()),
                    )
                },
                radius = { ModuleScoreboard.previewRadius() },
            ),
            // ---------------- 【NEW】Logo / Keybinds / InfoRender / ArmorDurability
            HudElement(
                label = "Logo", baseW = 173f, baseH = 70f,
                anchor = { _, _ ->
                    val p = ModuleLogo.previewPos()
                    floatArrayOf(p[0], p[1], ModuleLogo.previewWidth(), ModuleLogo.previewHeight())
                },
                onDrag = { x, y, _, _, _, _ -> ModuleLogo.applyPreviewDrag(x, y) },
                radius = { 4f },
                scale = { ModuleLogo.previewScale() },
                applyScale = { s -> ModuleLogo.applyPreviewScale(s) },
            ),
            HudElement(
                label = "Keybinds", baseW = 140f, baseH = 90f,
                anchor = { _, _ ->
                    val p = ModuleKeybindsHud.previewPos()
                    floatArrayOf(p[0], p[1], ModuleKeybindsHud.previewWidth(), ModuleKeybindsHud.previewHeight())
                },
                onDrag = { x, y, _, _, _, _ -> ModuleKeybindsHud.applyPreviewDrag(x, y) },
                radius = { 4f },
                scale = { ModuleKeybindsHud.previewScale() },
                applyScale = { s -> ModuleKeybindsHud.applyPreviewScale(s) },
            ),
            HudElement(
                label = "InfoRender", baseW = 210f, baseH = 18f,
                anchor = { w, _ ->
                    val p = ModuleInfoRender.previewPos(w)
                    floatArrayOf(p[0], p[1], ModuleInfoRender.previewWidth(), ModuleInfoRender.previewHeight())
                },
                onDrag = { x, y, _, _, sw, _ -> ModuleInfoRender.applyPreviewDrag(x, y, sw) },
                radius = { 4f },
                scale = { ModuleInfoRender.previewScale() },
                applyScale = { s -> ModuleInfoRender.applyPreviewScale(s) },
            ),
            HudElement(
                label = "ArmorDurability", baseW = 76f, baseH = 32f,
                anchor = { w, h ->
                    val p = ModuleArmorDurability.previewPos(w, h)
                    floatArrayOf(p[0], p[1], ModuleArmorDurability.previewWidth(), ModuleArmorDurability.previewHeight())
                },
                onDrag = { x, y, _, _, sw, sh -> ModuleArmorDurability.applyPreviewDrag(x, y, sw, sh) },
                radius = { 4f },
                scale = { ModuleArmorDurability.previewScale() },
                applyScale = { s -> ModuleArmorDurability.applyPreviewScale(s) },
            ),
        )
    }
}

// ------------------------------------------------------------ 【NEW】文本宽度缓存

/**
 * ClickGUI 文本宽度缓存: Minecraft Font#width 每帧对每个条目重复测量是主要开销之一,
 * 以 (文本, 缩放档位) 为键缓存结果, 字体对象变化 (资源重载) 时由 revision 失效。
 */
object ClickGuiTextCache {
    private val cache = HashMap<String, Int>(512)
    @Volatile
    private var revision = 0

    fun width(font: net.minecraft.client.gui.Font, text: String): Int {
        val key = if (revision == 0) text else "$revision|$text"
        return cache.getOrPut(key) { font.width(text) }
    }

    fun invalidate() {
        revision++
        cache.clear()
    }
}
