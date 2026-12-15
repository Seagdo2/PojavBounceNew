package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.utils.network.sendPacketSilently
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket
import net.minecraft.world.phys.BlockHitResult
import java.util.ArrayList

object ModuleViaPacketFix : ClientModule("ViaPacketFix", GPCategories.ADD_PLUS), EventListener {

    private val placeTimingFix by boolean("PlaceTimingFix", true)
    private val c08Fix by boolean("C08Fix", false)

    private var lastYaw = 0.0f
    private var lastPitch = 0.0f
    private var hasRotation = false
    private val delayedPackets = ArrayList<Packet<*>>()

    private val packetHandler = handler<PacketEvent> { event ->
        if (!enabled) {
            return@handler
        }
        if (event.origin != TransferOrigin.OUTGOING) {
            return@handler
        }

        val packet = event.packet
        if (isRotationPacket(packet)) {
            recordRotation(packet)
        } else if (packet is ServerboundUseItemOnPacket) {
            if (placeTimingFix && !raycastHitsBlock()) {
                event.cancelEvent()
                return@handler
            }

            if (c08Fix) {
                event.cancelEvent()
                synchronized(delayedPackets) {
                    delayedPackets.add(packet)
                }
            }
        }
    }

    private val tickHandler = handler<GameTickEvent> {
        synchronized(delayedPackets) {
            if (delayedPackets.isNotEmpty()) {
                for (packet in delayedPackets) {
                    runCatching { sendPacketSilently(packet) }
                }
                delayedPackets.clear()
            }
        }
    }

    private fun isRotationPacket(packet: Packet<*>): Boolean {
        if (packet !is ServerboundMovePlayerPacket) {
            return false
        }
        return packet.javaClass.simpleName.contains("Rot")
    }

    private fun recordRotation(packet: Packet<*>) {
        val rot = packet as? ServerboundMovePlayerPacket.Rot ?: packet as? ServerboundMovePlayerPacket.PosRot ?: return
        lastYaw = rot.getYRot(0.0f)
        lastPitch = rot.getXRot(0.0f)
        hasRotation = true
    }

    private fun raycastHitsBlock(): Boolean {
        val mc = Minecraft.getInstance()
        val hitResult = mc.hitResult ?: return false
        return hitResult is BlockHitResult
    }

}
