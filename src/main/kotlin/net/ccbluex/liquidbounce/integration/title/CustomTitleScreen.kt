package net.ccbluex.liquidbounce.integration.title

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen
import com.mojang.realmsclient.RealmsMainScreen
import net.minecraft.SharedConstants
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen
import net.minecraft.client.gui.screens.options.OptionsScreen
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import kotlin.math.roundToInt

// ======== 颜色 (对齐 ThemeMod) ========
private val BUTTON_BG     = ARGB.color(230, 24, 24, 30)
private val BUTTON_HOVER  = ARGB.color(255, 70, 70, 78)
private val ICON_PLATE    = ARGB.color(230, 24, 24, 30)
private val ICON_PLATE_HV = ARGB.color(255, 70, 70, 78)
private val SMALL_BG      = ARGB.color(200, 24, 24, 30)
private val SMALL_HOVER   = ARGB.color(255, 70, 70, 78)
private val TEXT_MAIN     = -1
private val TEXT_SMALL    = ARGB.color(255, 200, 200, 210)
private val OVERLAY       = ARGB.color(30, 0, 0, 0) // 【NEW】主菜单背景黑色不透明度 100 → 30

// ======== 尺寸 (对齐 ThemeMod) ========
private const val BTN_W   = 300
private const val BTN_H   = 46
private const val ICON_SZ = 34
private const val BTN_GAP = 12
private const val START_X = 40
private const val SMALL_H = 20
private const val SM_ICON_SZ = 14

// ======== LiquidBounce Logo (1920x721) ========
private val LOGO_TEX = Identifier.fromNamespaceAndPath("liquidbounce", "textures/gui/logo_banner.png")
private const val LOGO_SRC_W = 1920
private const val LOGO_SRC_H = 721
private const val LOGO_DEST_H = 80
private val LOGO_DEST_W = (LOGO_DEST_H.toFloat() * LOGO_SRC_W / LOGO_SRC_H).roundToInt()

// ======== 按钮图标 (PNG 64x64, 已存在于 assets/liquidbounce/textures/clickgui/) ========
private fun clickGuiIcon(name: String): Identifier =
    Identifier.fromNamespaceAndPath("liquidbounce", "textures/clickgui/$name.png")

private val ICON_COMBAT = clickGuiIcon("icon-combat")    // 单人游戏
private val ICON_PLAYER = clickGuiIcon("icon-player")    // 多人游戏
private val ICON_CROSS  = clickGuiIcon("icon-cross")     // 退出

// ======== 动画参数 (对齐 ThemeMod) ========
private const val ANIM_MS    = 400L
private const val STAGGER_MS = 100L
private const val PRESS_MS   = 120L

// ======== 按钮定义 ========
private data class BigBtn(
    val title: String,
    val icon: Identifier?,          // PNG图标 (null则显示文字缩写)
    val fallback: String,           // 文字缩写备用
    val onClick: (CustomTitleScreen) -> Unit
)

private data class SmBtn(
    val title: String,
    val icon: Identifier?,
    val onClick: (CustomTitleScreen) -> Unit
)

/** 3 个大按钮 (左侧主列, 用PNG图标) */
private val BIG_BTNS = listOf(
    BigBtn("Singleplayer", ICON_COMBAT, "SP") { screen ->
        Minecraft.getInstance().gui.setScreen(SelectWorldScreen(screen))
    },
    BigBtn("Multiplayer",  ICON_PLAYER, "MP") { screen ->
        Minecraft.getInstance().gui.setScreen(JoinMultiplayerScreen(screen))
    },
    BigBtn("Options",      null,       "OP") { screen ->
        Minecraft.getInstance().gui.setScreen(OptionsScreen(screen, Minecraft.getInstance().options))
    },
    // 【NEW】退出按钮改为与单人游戏同尺寸的大按钮 (原为 20px 高的小按钮)
    BigBtn("Quit",         ICON_CROSS, "Q") { _ ->
        Minecraft.getInstance().stop()
    },
)

/** 【NEW】小按钮行: 还原原版辅助功能设置 + Realms (尺寸=被改前的退出按钮, 风格/动画一致) */
private val SMALL_BTNS = listOf(
    SmBtn("Accessibility...", null) { screen ->
        Minecraft.getInstance().gui.setScreen(
            AccessibilityOptionsScreen(screen, Minecraft.getInstance().options)
        )
    },
    SmBtn("Realms", null) { screen ->
        Minecraft.getInstance().gui.setScreen(RealmsMainScreen(screen))
    },
)

class CustomTitleScreen : Screen(Component.literal("LiquidBounce")) {

    /**
     * 【NEW】自适应布局: 依据当前界面尺寸(GUI Scale)缩放大按钮列/小按钮行/Logo,
     * 任意分辨率下所有按钮完整显示, 不会出现按钮过大且渲染不全。
     */
    private class TitleLayout(
        val scale: Float,
        val btnW: Int, val btnH: Int, val iconSz: Int, val gap: Int, val radius: Int,
        val bigStartY: Int,
        val smH: Int, val smIconSz: Int, val smStartY: Int, val smTotalW: Int,
        val logoH: Int, val logoW: Int, val logoY: Int,
    )

    private fun computeLayout(): TitleLayout {
        // 大按钮列基准高度
        val columnBaseH = BIG_BTNS.size * BTN_H + (BIG_BTNS.size - 1) * BTN_GAP
        // 预留: 底部版本信息行(10+14) + 小按钮行(SMALL_H+8) + 顶部边距(16)
        val reserved = 24 + (SMALL_H + 8) + (LOGO_DEST_H + 16) + 16
        val availH = (height - reserved).coerceAtLeast(BTN_H / 2)
        var scale = minOf(
            1f,
            availH.toFloat() / columnBaseH,
            (width - START_X - 8).toFloat() / BTN_W,
        )
        scale = scale.coerceIn(0.3f, 1f)

        val btnW = (BTN_W * scale).roundToInt().coerceAtLeast(100)
        val btnH = (BTN_H * scale).roundToInt().coerceAtLeast(18)
        val iconSz = (ICON_SZ * scale).roundToInt().coerceAtLeast(10)
        val gap = (BTN_GAP * scale).roundToInt().coerceAtLeast(4)
        val radius = (6f * scale).roundToInt().coerceIn(2, 6)

        val columnH = BIG_BTNS.size * btnH + (BIG_BTNS.size - 1) * gap
        // 【NEW】按钮列下移: Singleplayer 位于屏幕左侧中部偏上一点点, 其余按钮在其下方
        val bigStartY = ((height - columnH) / 2 + height / 24).coerceAtLeast(56)

        val smH = (SMALL_H * scale).roundToInt().coerceAtLeast(12)
        val smIconSz = (SM_ICON_SZ * scale).roundToInt().coerceAtLeast(8)
        val smStartY = height - 10 - smH - 8
        val smTotalW = SMALL_BTNS.sumOf { smBtnWidth(it, smIconSz) + 8 } - 8

        val logoH = (LOGO_DEST_H * scale).roundToInt().coerceAtLeast(12)
        val logoW = (logoH.toFloat() * LOGO_SRC_W / LOGO_SRC_H).roundToInt()
        val logoY = (bigStartY - logoH - 16).coerceAtLeast(2)

        return TitleLayout(scale, btnW, btnH, iconSz, gap, radius,
            bigStartY, smH, smIconSz, smStartY, smTotalW, logoH, logoW, logoY)
    }

    private var toggledAtMs = System.currentTimeMillis()
    private var hoveredBig = -1
    private var hoveredSm  = -1
    private var pressedBig = -1
    private var pressedSm  = -1
    private var pressedAtMs = 0L
    private var pendingClick: (() -> Unit)? = null

    override fun isPauseScreen() = false
    override fun shouldCloseOnEsc() = false
    // 不覆写 extractBackground → 保留 MC 原版背景

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        // 半透明遮罩
        ctx.fill(0, 0, width, height, OVERLAY)

        hoveredBig = -1
        hoveredSm = -1

        // 延迟点击 (对齐 ThemeMod)
        if (pendingClick != null && (pressedBig >= 0 || pressedSm >= 0)) {
            if (System.currentTimeMillis() - pressedAtMs >= PRESS_MS) {
                val act = pendingClick
                pendingClick = null
                pressedBig = -1
                pressedSm = -1
                act?.invoke()
            }
        }

        // ======== 【NEW】自适应布局 ========
        val layout = computeLayout()

        // ======== LiquidBounce Logo (替代 Minecraft 标题, 随比例缩放) ========
        if (layout.logoY > 0) {
            ctx.blit(
                RenderPipelines.GUI_TEXTURED,
                LOGO_TEX,
                START_X, layout.logoY,
                0f, 0f,
                layout.logoW, layout.logoH,
                LOGO_SRC_W, LOGO_SRC_H,
                LOGO_SRC_W, LOGO_SRC_H
            )
        }

        // ======== 大按钮 (左侧主列) ========
        for ((i, btn) in BIG_BTNS.withIndex()) {
            val prog = animProgress(i)
            if (prog <= 0.01f) continue
            val offX = ((1f - prog) * -260f).roundToInt()
            val x = START_X + offX
            val y = layout.bigStartY + i * (layout.btnH + layout.gap)
            val hovered = mouseX in x..(x + layout.btnW) && mouseY in y..(y + layout.btnH) && offX == 0
            if (hovered) hoveredBig = i
            val press = pressScale(i)
            drawBigBtn(ctx, btn, x, y, layout, hovered, press)
        }

        // ======== 小按钮行 (右对齐, 位于右下角版本信息上方) ========
        var smX = width - layout.smTotalW - 4
        for ((i, btn) in SMALL_BTNS.withIndex()) {
            val prog = animProgress(BIG_BTNS.size + i)
            val w = smBtnWidth(btn, layout.smIconSz)
            if (prog <= 0.01f) { smX += w + 8; continue }
            val offX = ((1f - prog) * 80f).roundToInt()
            val x = smX + offX
            val hovered = mouseX in x..(x + w) && mouseY in layout.smStartY..(layout.smStartY + layout.smH) && offX == 0
            if (hovered) hoveredSm = i
            val press = if (pressedSm == i) pressScale(BIG_BTNS.size + i) else 1f
            drawSmBtn(ctx, btn, x, layout.smStartY, w, layout, hovered, press)
            smX += w + 8
        }

        // ======== 【NEW】还原原版版本信息: 左下角版本号 + 右下角版权 ========
        var versionString = "Minecraft " + SharedConstants.getCurrentVersion().name()
        if (Minecraft.getInstance().isDemo()) {
            versionString = "$versionString Demo"
        }
        ctx.text(font, versionString, 2, height - 10, TEXT_SMALL, false)

        val copyrightText = net.minecraft.network.chat.Component.translatable("title.credits")
        val copyrightW = font.width(copyrightText)
        ctx.text(font, copyrightText, width - copyrightW - 2, height - 10, TEXT_SMALL, false)

        // 【NEW】LiquidBounce 标识移至右上角 (原左下角)
        ctx.text(font, "LiquidBounce", width - font.width("LiquidBounce") - 4, 4, TEXT_SMALL, false)

        // ======== 【NEW】账号管理器按钮 (右上方偏下, 高度≈1.5倍大按钮, 长度更短) ========
        drawAccountButton(ctx, mouseX, mouseY)
    }

    /** 【NEW】账号管理器按钮几何 (渲染与点击共用) */
    private fun accountButtonRect(): IntArray {
        val h = (BTN_H * 1.5f).roundToInt()
        val w = 220
        val x = width - w - 40
        val y = 30
        return intArrayOf(x, y, w, h)
    }

    private fun drawAccountButton(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val font = font
        val (ax, ay, aw, ah) = accountButtonRect()
        val hovered = mouseX in ax..(ax + aw) && mouseY in ay..(ay + ah)
        fillRounded(ctx, ax, ay, ax + aw, ay + ah, 6, if (hovered) BUTTON_HOVER else BUTTON_BG)

        // 左侧: 当前玩家皮肤头像
        val faceSz = ah - 14
        drawAccountHead(ctx, currentSkin(), ax + 8, ay + 7, faceSz)

        // 右侧: 账号名 + 游玩时间
        val name = runCatching { Minecraft.getInstance().user.name }.getOrDefault("Player")
        val maxNameW = aw - faceSz - 24
        val displayName = if (font.width(name) > maxNameW) font.plainSubstrByWidth(name, maxNameW - 8) + "…" else name
        ctx.text(font, displayName, ax + faceSz + 16, ay + (ah / 2) - 11, TEXT_MAIN, false)
        val timeText = "本次游玩: " + SessionClock.playTimeText()
        ctx.text(font, timeText, ax + faceSz + 16, ay + (ah / 2) + 1, TEXT_SMALL, false)
    }

    // ==================== 交互 ====================

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        if (click.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, doubled)
        }
        val mx = click.x.toInt()
        val my = click.y.toInt()

        // 【NEW】点击判定与渲染共用同一份自适应几何, 缩放后依然精确
        val layout = computeLayout()

        // 【NEW】账号管理器按钮
        val (ax, ay, aw, ah) = accountButtonRect()
        if (mx in ax..(ax + aw) && my in ay..(ay + ah)) {
            Minecraft.getInstance().gui.setScreen(AccountManagerScreen(this))
            return true
        }

        // 大按钮
        for ((i, btn) in BIG_BTNS.withIndex()) {
            val y = layout.bigStartY + i * (layout.btnH + layout.gap)
            if (mx in START_X..(START_X + layout.btnW) && my in y..(y + layout.btnH)) {
                pressedBig = i
                pressedAtMs = System.currentTimeMillis()
                pendingClick = { btn.onClick(this) }
                return true
            }
        }

        // 小按钮 (右对齐, 与渲染位置一致)
        var smX = width - layout.smTotalW - 4
        for ((i, btn) in SMALL_BTNS.withIndex()) {
            val w = smBtnWidth(btn, layout.smIconSz)
            if (mx in smX..(smX + w) && my in layout.smStartY..(layout.smStartY + layout.smH)) {
                pressedSm = i
                pressedAtMs = System.currentTimeMillis()
                pendingClick = { btn.onClick(this) }
                return true
            }
            smX += w + 8
        }

        return super.mouseClicked(click, doubled)
    }

    // ==================== 大按钮绘制 (PNG图标 + 对齐 ThemeMod) ====================

    private fun drawBigBtn(ctx: GuiGraphicsExtractor, btn: BigBtn, x: Int, y: Int, layout: TitleLayout, hovered: Boolean, press: Float) {
        val bw = (layout.btnW * press).roundToInt().coerceAtLeast(1)
        val bh = (layout.btnH * press).roundToInt().coerceAtLeast(1)
        val bx = x + (layout.btnW - bw) / 2
        val by = y + (layout.btnH - bh) / 2
        val r = layout.radius

        // 深灰圆角背景
        fillRounded(ctx, bx, by, bx + bw, by + bh, r, if (hovered) BUTTON_HOVER else BUTTON_BG)

        // 图标底板 (左侧方格)
        val iconSz = layout.iconSz
        val ix = bx + 8
        val iy = by + (bh - iconSz) / 2
        fillRounded(ctx, ix, iy, ix + iconSz, iy + iconSz, 3, if (hovered) ICON_PLATE_HV else ICON_PLATE)

        // 图标 (PNG blit 或文字缩写)
        if (btn.icon != null) {
            drawIcon(ctx, btn.icon, ix, iy, iconSz)
        } else {
            val lw = font.width(btn.fallback)
            val lh = font.lineHeight
            ctx.text(font, btn.fallback, ix + (iconSz - lw) / 2, iy + (iconSz - lh) / 2, TEXT_MAIN, false)
        }

        // 按钮标题
        ctx.text(font, btn.title, ix + ICON_SZ + 14, by + (bh - font.lineHeight) / 2, TEXT_MAIN, false)
    }

    // ==================== 小按钮绘制 (PNG图标) ====================

    private fun drawSmBtn(ctx: GuiGraphicsExtractor, btn: SmBtn, x: Int, y: Int, w: Int, layout: TitleLayout, hovered: Boolean, press: Float) {
        val pw = (w * press).roundToInt().coerceAtLeast(1)
        val ph = (layout.smH * press).roundToInt().coerceAtLeast(1)
        val px = x + (w - pw) / 2
        val py = y + (layout.smH - ph) / 2

        fillRounded(ctx, px, py, px + pw, py + ph, 4, if (hovered) SMALL_HOVER else SMALL_BG)

        var textX = px
        // 图标 (如有)
        if (btn.icon != null) {
            val iconSize = layout.smIconSz
            val iconY = py + (ph - iconSize) / 2
            drawIcon(ctx, btn.icon, px + 4, iconY, iconSize)
            textX = px + 4 + iconSize + 4
        }

        val tw = font.width(btn.title)
        ctx.text(font, btn.title, textX + (pw - (textX - px) - tw) / 2, py + (ph - font.lineHeight) / 2, TEXT_MAIN, false)
    }

    // ==================== PNG图标绘制 (对齐 ThemeMod blit 调用) ====================

    /** 在 (x,y) 位置绘制 64x64 图标, 缩放到 size×size, 保持比例居中 */
    private fun drawIcon(ctx: GuiGraphicsExtractor, iconId: Identifier, x: Int, y: Int, size: Int) {
        val pad = 4
        val inner = size - pad * 2
        if (inner <= 0) return
        // 64x64 正方形 → 等比缩放填满 inner×inner
        val dx = x + pad
        val dy = y + pad
        ctx.blit(
            RenderPipelines.GUI_TEXTURED,
            iconId,
            dx, dy,
            0f, 0f,
            inner, inner,     // 目标尺寸 (等比缩放)
            64, 64,           // 源区域 (全图)
            64, 64            // 纹理总尺寸
        )
    }

    private fun smBtnWidth(btn: SmBtn, smIconSz: Int = SM_ICON_SZ): Int {
        val iconW = if (btn.icon != null) smIconSz + 8 else 0
        return font.width(btn.title) + iconW + 16
    }

    // ==================== 动画 (完全对齐 ThemeMod) ====================

    private fun animProgress(index: Int): Float {
        val elapsed = System.currentTimeMillis() - toggledAtMs
        val delay = index * STAGGER_MS
        val local = (elapsed - delay).coerceIn(0, ANIM_MS)
        return local.toFloat() / ANIM_MS
    }

    private fun pressScale(index: Int): Float {
        val isPressed = (pressedBig >= 0 && index == pressedBig) ||
            (pressedSm >= 0 && index == BIG_BTNS.size + pressedSm)
        if (!isPressed) return 1f
        val t = ((System.currentTimeMillis() - pressedAtMs).toFloat() / PRESS_MS).coerceIn(0f, 1f)
        return if (t < 0.5f) 1f - 0.08f * (t / 0.5f) else 0.92f + 0.04f * ((t - 0.5f) / 0.5f)
    }

    // ==================== 圆角矩形 (对齐 ThemeMod) ====================

    private fun fillRounded(ctx: GuiGraphicsExtractor, x0: Int, y0: Int, x1: Int, y1: Int, r: Int, color: Int) {
        val w = x1 - x0
        val h = y1 - y0
        if (w <= 0 || h <= 0) return
        val radius = r.coerceAtMost(w / 2).coerceAtMost(h / 2).coerceAtLeast(0)
        if (radius <= 0) { ctx.fill(x0, y0, x1, y1, color); return }
        val r2 = radius.toDouble() * radius
        for (row in 0 until h) {
            val yy = y0 + row
            val inset = when {
                row < radius -> {
                    val dy = (radius - 1 - row).toDouble()
                    (radius - kotlin.math.sqrt((r2 - dy * dy).coerceAtLeast(0.0))).toInt().coerceIn(0, radius)
                }
                row >= h - radius -> {
                    val dy = (row - (h - radius)).toDouble()
                    (radius - kotlin.math.sqrt((r2 - dy * dy).coerceAtLeast(0.0))).toInt().coerceIn(0, radius)
                }
                else -> 0
            }
            ctx.fill(x0 + inset, yy, x1 - inset, yy + 1, color)
        }
    }
}
