package gp.pro

import net.ccbluex.liquidbounce.event.EventListener
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.NotificationEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TickPacketProcessEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.features.module.modules.movement.autododge.ModuleAutoDodge
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.client.notification
import net.ccbluex.liquidbounce.utils.network.handlePacket
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket
import net.minecraft.network.protocol.game.ClientboundLoginPacket
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import net.minecraft.network.protocol.game.ServerboundChatPacket
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.phys.Vec3
import java.util.concurrent.ConcurrentLinkedQueue

object DelayBlinkPacketManager : EventListener {

    class DelayPacket(val packet: Packet<*>, val ticks: Int, val origin: TransferOrigin)

    private val packets = ConcurrentLinkedQueue<DelayPacket>()

    @Volatile
    var clear: Boolean = false
        set(value) {
            field = value
        }

    private var enabled = false
    private var ticks = 0
    private var full = false
    private var damage = false

    private val tickPacketProcessEventHandler = handler<TickPacketProcessEvent> {
        if (!enabled) {
            return@handler
        }

        if (clear) {
            packets.removeIf { p ->
                handle(p)
                true
            }
            clear = false
            enabled = false
            notifyMessage("Already handled all packets")
        } else {
            packets.removeIf { p ->
                if (p.ticks + ModuleDelayBlink.delay < ticks) {
                    handle(p)
                    true
                } else {
                    false
                }
            }
        }
    }

    private val packetEventHandler = handler<PacketEvent> { event ->
        if (!enabled) {
            return@handler
        }

        val packet = event.packet

        if (packet is ClientboundPlayerChatPacket || packet is ClientboundSystemChatPacket ||
            packet is ServerboundChatPacket || packet is ServerboundChatCommandPacket
        ) {
            return@handler
        }

        if (packet is ClientboundPlayerPositionPacket) {
            if (ModuleDelayBlink.disableWhen.contains(ModuleDelayBlink.DisableWhen.FLAG)) {
                notifyMessage("Auto disable for flag")
                ModuleDelayBlink.enabled = false
                return@handler
            }
        } else if (packet is ServerboundInteractPacket) {
            if (ModuleDelayBlink.disableWhen.contains(ModuleDelayBlink.DisableWhen.ATTACK)) {
                notifyMessage("Auto disable for attacking")
                ModuleDelayBlink.enabled = false
            }
        } else if (packet is ClientboundDamageEventPacket) {
            if (ModuleDelayBlink.disableWhen.contains(ModuleDelayBlink.DisableWhen.RECEIVE_HIT) &&
                packet.entityId() == playerId()
            ) {
                damage = true
            }
        } else if (packet is ClientboundSetEntityMotionPacket) {
            if (ModuleDelayBlink.disableWhen.contains(ModuleDelayBlink.DisableWhen.RECEIVE_HIT) &&
                packet.id() == playerId() && damage
            ) {
                damage = false
                notifyMessage("Auto disable for receiving hit")
                ModuleDelayBlink.enabled = false
            }
        } else {
            if (packet is ClientboundRespawnPacket || packet is ClientboundLoginPacket ||
                packet is ClientboundDisconnectPacket
            ) {
                ModuleDelayBlink.enabled = false
                return@handler
            }

            if (packet is ClientboundSoundPacket) {
                if (packet.sound.value() == SoundEvents.EXPERIENCE_ORB_PICKUP) {
                    return@handler
                }
            } else if (packet is ClientboundSetHealthPacket && packet.health <= 0.0f) {
                ModuleDelayBlink.enabled = false
                return@handler
            }
        }

        if (ModuleDelayBlink.delayPacketTypes.contains(event.origin)) {
            event.cancelEvent()
            packets.add(DelayPacket(packet, ticks, event.origin))
        }
    }

    private val tickHandler = handler<GameTickEvent> {
        if (!ModuleDelayBlink.enabled) {
            return@handler
        }

        if (!enabled) {
            startCollecting()
        }

        val delay = ModuleDelayBlink.delay
        if (++ticks <= delay) {
            if (ModuleDelayBlink.displayDelay) {
                notifyMessage("Delay: $ticks / $delay ticks")
            }
        } else if (!full) {
            notifyMessage("Start handling the packets $delay ticks ago...")
            full = true
        }

        if (ModuleDelayBlink.avoidArrow) {
            val positions = getPositions()
            if (positions.isNotEmpty()) {
                val first = positions.first()
                if (ModuleAutoDodge.getInflictedHit(first) != null) {
                    val evadingPacket = findAvoidingArrowPacket()
                    if (evadingPacket == null) {
                        notifyWithNotification("Failed to avoid arrow", NotificationEvent.Severity.INFO)
                    } else {
                        flushPosition(evadingPacket.idx)
                        if (evadingPacket.ticksToImpact != null) {
                            notifyWithNotification("Trying to avoid arrow...", NotificationEvent.Severity.INFO)
                        } else {
                            notifyWithNotification("Arrow avoided", NotificationEvent.Severity.INFO)
                        }
                    }
                }
            }
        }
    }

    private fun startCollecting() {
        enabled = true
        packets.clear()
        ticks = 0
        full = false
        damage = false
        notifyMessage("Start collecting packets...")
    }

    private fun getPositions(): List<Vec3> {
        val positions = ArrayList<Vec3>()
        for (delayPacket in packets) {
            val packet = delayPacket.packet
            if (packet is ServerboundMovePlayerPacket && packet.hasPosition()) {
                positions.add(Vec3(packet.getX(0.0), packet.getY(0.0), packet.getZ(0.0)))
            }
        }
        return positions
    }

    private fun findAvoidingArrowPacket(): ModuleAutoDodge.EvadingPacket? {
        var idx = 0
        var bestIdx: Int? = null
        var bestTickDelta = 0

        for (position in getPositions()) {
            idx++
            val hitInfo = ModuleAutoDodge.getInflictedHit(position)
            if (hitInfo == null) {
                return ModuleAutoDodge.EvadingPacket(idx, null)
            }

            if (hitInfo.tickDelta > bestTickDelta) {
                bestTickDelta = hitInfo.tickDelta
                bestIdx = idx
            }
        }

        return bestIdx?.let { ModuleAutoDodge.EvadingPacket(it, bestTickDelta) }
    }

    private fun flushPosition(count: Int) {
        var flushed = 0
        val iterator = packets.iterator()
        while (iterator.hasNext()) {
            val delayPacket = iterator.next()
            val packet = delayPacket.packet
            if (packet is ServerboundMovePlayerPacket && packet.hasPosition()) {
                flushed++
            }
            handle(delayPacket)
            iterator.remove()
            if (flushed >= count) {
                break
            }
        }
    }

    private fun handle(delayPacket: DelayPacket) {
        if (delayPacket.origin == TransferOrigin.OUTGOING) {
            sendPacketNoEvent(delayPacket.packet)
        } else {
            handlePacket(delayPacket.packet)
        }
    }

    private fun sendPacketNoEvent(packet: Packet<*>) {
        val connection = Minecraft.getInstance().connection?.connection ?: return
        runCatching { connection.send(packet, null, true) }
    }

    private fun playerId(): Int = Minecraft.getInstance().player?.id ?: -1

    private fun notifyMessage(message: String) {
        runCatching { chat("[DelayBlink] $message") }
    }

    private fun notifyWithNotification(message: String, severity: NotificationEvent.Severity) {
        runCatching {
            chat("[DelayBlink] $message")
            notification("DelayBlink", message, severity)
        }
    }

}
