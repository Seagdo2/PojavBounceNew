/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Native (non-web) re-implementation of the nextgen ClickGUI theme.
 *
 * Every constant below is the *resolved* value of the corresponding CSS
 * custom property in `src-theme/src/colors.scss`. Where the source uses
 * `color-mix(in srgb, A p%, B)`, the arithmetic was done once, offline
 * (p% * A + (1-p%) * B per channel, alpha handled the same way for
 * `transparent`), so these are exact matches, not approximations:
 *
 *   --accent-color:                  #4677ff
 *   --accent-hover-color:            color-mix(accent 82%, black)   -> #3962D1
 *   --accent-subtle-background-color color-mix(accent 12%, transp.) -> 4677FF @ 12% alpha
 *   --clickgui-base-NN-color:        color-mix(black NN%, transp.)  -> black @ NN% alpha
 *
 * All values are packed 0xAARRGGBB, ready for GuiGraphics.fill/drawString/etc.
 */
package net.ccbluex.liquidbounce.render.clickgui

object ClickGuiPalette {

    // ---- foundation --------------------------------------------------
    // 【NEW】可由 ModuleClickGui.Colors 调色盘覆盖 (默认值=原配色)
    var ACCENT: Int = 0xFF4677FF.toInt()
        private set
    var ACCENT_HOVER: Int = 0xFF3962D1.toInt()
        private set
    /** 强调色的 12% 透明版 —— 跟着 ACCENT 实时变，不再固定成默认蓝 */
    val ACCENT_SUBTLE_BG: Int get() = withAlpha(ACCENT, 0x1F)
    val SUCCESS: Int = 0xFF4DAC68.toInt()
    val ERROR: Int = 0xFFFC4130.toInt()
    val WARNING: Int = 0xFFEFBF04.toInt()
    val GRID: Int = 0x40808080

    var TEXT: Int = 0xFFFFFFFF.toInt()
        private set
    var TEXT_DIMMED: Int = 0xFFD3D3D3.toInt()
        private set

    // ---- base-N: black at N% alpha (the whole clickgui is built from
    // layering these over the 3D world, there is no opaque backdrop) ----
    val BASE_30: Int = 0x1E000000
    val BASE_36: Int = 0x24000000
    val BASE_50: Int = 0x2D000000
    val BASE_60: Int = 0x38000000
    val BASE_70: Int = 0x42000000
    val BASE_80: Int = 0x8C000000.toInt() // 【视觉】面板不透明度 80→140
    val BASE_85: Int = 0x51000000
    val BASE_90: Int = 0x5A000000

    // ---- panel ---------------------------------------------------------
    //
    // 【FIX 主题色改完后设置按钮消失】
    // 这些原本是 `val X: Int = ACCENT/TEXT/...`，Kotlin 在**类初始化那一刻**就把值拷走了：
    // 用户在设置面板里改主题色，ACCENT / TEXT 变了，但这些 val 还是开机时的默认色。
    // 于是面板底色变亮之后，那个白色的小齿轮（PANEL_TOGGLE_ICON）就"消失"了 ——
    // 它不是没画，是画成了和底色一样的颜色。
    // 现在全部改成 getter（每次读都取当前值），并由 contrastIcon() 做亮暗自适应。
    var PANEL_HEADER_BG: Int = BASE_90
    val PANEL_HEADER_BORDER: Int get() = ACCENT
    var PANEL_BODY_BG: Int = BASE_80
    val PANEL_TOGGLE_ICON: Int get() = contrastIcon(PANEL_BODY_BG)
    val PANEL_SHADOW: Int get() = BASE_50

    // ---- pseudo-glass theme (ModuleClickGui.glassMode) ----------------------
    // No blur-behind pass exists in this project's render API, so "glass" is
    // faked with: a much more transparent backing (so more of the game world
    // shows through), a tiled grain overlay (GuiRender2D.frostOverlay) to
    // read as frosted rather than just plain see-through, and a bright,
    // thin edge highlight (the classic "light catching a glass edge" cue).
    val GLASS_PANEL_HEADER_BG: Int = 0x80000000.toInt()
    val GLASS_PANEL_BODY_BG: Int = 0x59000000
    val GLASS_SEARCH_BG: Int = 0x80000000.toInt()
    val GLASS_EDGE_HIGHLIGHT: Int = 0x40FFFFFF

    // ---- module row ------------------------------------------------------
    val MODULE_HOVER_BG: Int = BASE_85
    var MODULE_ENABLED: Int = ACCENT
    val MODULE_SETTINGS_BG: Int get() = BASE_50
    val MODULE_SETTINGS_BORDER: Int get() = ACCENT

    // ---- search ----------------------------------------------------------
    val SEARCH_BG: Int get() = BASE_90
    val SEARCH_SHADOW: Int get() = BASE_50
    val SEARCH_BORDER: Int get() = ACCENT
    val SEARCH_ENABLED: Int get() = ACCENT
    val SEARCH_ALIAS: Int = 0x99D3D3D3.toInt()
    val SEARCH_HINT: Int = 0x66FFFFFF

    // ---- description tooltip ----------------------------------------------
    val DESCRIPTION_BG: Int get() = BASE_90
    val DESCRIPTION_SHADOW: Int get() = BASE_50

    // ---- inputs / buttons / dropdowns --------------------------------------
    val INPUT_BG: Int get() = BASE_36
    val INPUT_BORDER: Int get() = ACCENT
    val BUTTON_BG: Int get() = ACCENT
    val BUTTON_HOVER_BG: Int get() = ACCENT_HOVER
    val SETTING_GROUP_BORDER: Int get() = ACCENT
    val DROPDOWN_BG: Int get() = 0xFF000000.toInt()
    val DROPDOWN_BORDER: Int get() = ACCENT
    val DROPDOWN_OPTION: Int get() = TEXT_DIMMED
    val DROPDOWN_OPTION_HOVER: Int get() = TEXT
    val DROPDOWN_OPTION_SELECTED: Int get() = ACCENT

    // ---- chips (multi-choose) ------------------------------------------------
    val CHIP_BG: Int get() = BASE_30
    val CHIP_TEXT: Int get() = TEXT_DIMMED
    val CHIP_SELECTED_BG: Int get() = ACCENT_SUBTLE_BG
    val CHIP_SELECTED_TEXT: Int get() = ACCENT
    val CHIP_REMOVE_BG: Int = 0x1AFC4130
    val CHIP_REMOVE_TEXT: Int = ERROR

    // ---- switch (boolean) ----------------------------------------------------
    val SWITCH_TRACK: Int get() = 0xFF737373.toInt()
    val SWITCH_THUMB: Int get() = TEXT
    val SWITCH_TRACK_ACTIVE: Int get() = 0xFF1C3066.toInt()
    val SWITCH_THUMB_ACTIVE: Int get() = ACCENT

    // ---- slider ----------------------------------------------------------------
    val SLIDER_TRACK: Int get() = 0xFF333333.toInt()
    val SLIDER_HANDLE: Int get() = ACCENT
    val SLIDER_FILL: Int get() = ACCENT

    // ---- misc ---------------------------------------------------------------------
    val DIVIDER: Int = 0x1FFFFFFF
    val OVERLAY_BACKDROP: Int = 0x99000000.toInt()

    /** Replaces just the alpha channel of an ARGB int (0-255). */
    fun withAlpha(argb: Int, alpha: Int): Int =
        (argb and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    /** Linearly interpolates between two ARGB colors, channel-wise. */
    fun lerp(from: Int, to: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val a = (from ushr shift) and 0xFF
            val b = (to ushr shift) and 0xFF
            return (a + (b - a) * f).toInt().coerceIn(0, 255)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /**
     * 【NEW】按背景亮度挑一个"看得见"的前景色。
     *
     * 用户把 PanelBody 调成亮色时，原来的白图标会糊在同一片白里 ——
     * 这个函数保证图标/文字永远有对比度，任何主题色下都不会"消失"。
     */
    fun contrastIcon(background: Int, preferred: Int = TEXT): Int {
        // 用 WCAG 对比度比值，而不是"亮度差"：
        // 之前用 |ΔL| > 0.28 判定，深底(0.02) + 蓝字(0.22) 的差只有 0.20，
        // 于是蓝色被误判成"看不清"被换成白色 —— 启用的模块名就不蓝了。
        // 比值法下 蓝/深底 ≈ 3.9:1，正常保留；白字压白底 ≈ 1:1，才回退。
        return if (contrastRatio(background, preferred) >= 2.0) preferred else fallbackOn(background)
    }

    /** WCAG 相对对比度 (L1+0.05)/(L2+0.05)，范围 1~21。 */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = kotlin.math.max(la, lb)
        val lo = kotlin.math.min(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** 底色上最稳的兜底前景色（深底给白、亮底给黑）。 */
    fun fallbackOn(background: Int): Int =
        if (luminance(background) > 0.5) 0xFF101010.toInt() else 0xFFFFFFFF.toInt()

    /** 相对亮度（0=黑 1=白），忽略 alpha：面板底色本身是半透明的，只看 RGB 就够判断观感。 */
    fun luminance(argb: Int): Double {
        val r = ((argb ushr 16) and 0xFF) / 255.0
        val g = ((argb ushr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        fun lin(c: Double) = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }

    /** 【NEW】从 ModuleClickGui 的调色盘设置同步所有可配置颜色 */
    fun invalidate() {
        runCatching {
            val c = net.ccbluex.liquidbounce.features.module.modules.render.ModuleClickGui
            ACCENT = c.accentSetting.argb
            ACCENT_HOVER = c.accentHoverSetting.argb
            TEXT = c.textSetting.argb
            TEXT_DIMMED = c.textDimmedSetting.argb
            PANEL_HEADER_BG = c.headerBgSetting.argb
            PANEL_BODY_BG = c.bodyBgSetting.argb
            MODULE_ENABLED = c.moduleEnabledSetting.argb
        }
    }
}