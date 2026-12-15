package gp.pro

import net.ccbluex.liquidbounce.config.types.list.MultiChoiceListValue
import net.ccbluex.liquidbounce.config.types.list.Tagged
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TickPacketProcessEvent
import net.ccbluex.liquidbounce.event.events.GameTickEvent

object ModuleDelayBlink : ClientModule("DelayBlink", GPCategories.ADD_PLUS, disableOnQuit = true) {

    internal val delay by int("Delay", 20, 0..200, "ticks")
    internal val displayDelay by boolean("DisplayDelay", true)
    internal val avoidArrow by boolean("AvoidArrow", true)
    internal val disableWhen by multiEnumChoice<DisableWhen>("DisableWhen", DisableWhen.ATTACK)
    internal val delayPacketTypes by multiEnumChoice<TransferOrigin>("DelayPacketTypes", TransferOrigin.OUTGOING)

    private fun deactivate() {
        DelayBlinkPacketManager.clear = true
    }

    override fun onDisabled() {
        deactivate()
        super.onDisabled()
    }

    internal enum class DisableWhen(override val tag: String) : Tagged {
        FLAG("Flag"), ATTACK("Attack"), RECEIVE_HIT("ReceiveHit")
    }

}
