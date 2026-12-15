package net.ccbluex.liquidbounce.render.clickgui

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.render.clickgui.settings.ModuleBindRow

/**
 * 【NEW】ClickGUI 每帧悬停状态总线。
 *
 * - [hoveredModule]: 当帧被悬停的模块行, 由 NativeModuleRow.render 上报,
 *   NativeClickGuiScreen 渲染底部描述 (取自 zh_cn.json 的 description 键)。
 * - [activeBindRow]: 正在监听按键的 Bind 行, 屏幕按键事件优先路由到这里。
 *
 * 每帧 render 前调用 [beginFrame], 渲染后读取, 避免 GC 压力 (无分配)。
 */
object ClickGuiHover {

    @JvmStatic
    @Volatile
    var hoveredModule: ClientModule? = null
        private set

    @JvmStatic
    @Volatile
    var activeBindRow: ModuleBindRow? = null

    @JvmStatic
    fun offer(module: ClientModule) {
        hoveredModule = module
    }

    @JvmStatic
    fun beginFrame() {
        hoveredModule = null
    }

    @JvmStatic
    fun requestBindListen(row: ModuleBindRow) {
        activeBindRow = row
    }

    @JvmStatic
    fun clearBindListen(row: ModuleBindRow) {
        if (activeBindRow === row) activeBindRow = null
    }
}
