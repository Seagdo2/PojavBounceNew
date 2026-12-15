package gp.pro

import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.player.cheststealer.features.FeatureSilentScreen

object ModuleTurning : ClientModule("Turning", GPCategories.ADD_PLUS) {

    private val onlySilentScreen by boolean("OnlySilentScreen", true)

    @JvmStatic
    fun shouldTurn(): Boolean {
        return try {
            if (!enabled) {
                false
            } else if (onlySilentScreen) {
                FeatureSilentScreen.shouldHide
            } else {
                true
            }
        } catch (ignored: Throwable) {
            false
        }
    }

}
