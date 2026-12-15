package gp.pro

import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories

/**
 * MoreDamage：攻击时自动切到高锋利武器攻击（由 GpMoreDamageFix 处理数据包）。
 */
object ModuleMoreDamage : ClientModule("MoreDamage", GPCategories.ADD_PLUS) {

    internal val minSharp by int("MinSharp", 1, 1..5)
    internal val onGap by boolean("OnGap", false)

    private val packetHandler = handler<PacketEvent> { event ->
        GpMoreDamageFix.handle(event)
    }

}
