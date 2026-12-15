package gp.pro

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

object ModuleNoEsc : ClientModule("NoEsc", GPCategories.ADD_PLUS) {

    @JvmStatic
    fun shouldBlockEsc(): Boolean {
        if (!enabled) {
            return false
        }
        val screen = Minecraft.getInstance().gui.screen() ?: return false
        return screen is AbstractContainerScreen<*>
    }

}
