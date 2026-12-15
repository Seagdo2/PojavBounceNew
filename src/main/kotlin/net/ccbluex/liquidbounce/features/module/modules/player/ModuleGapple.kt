package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.MovementInputEvent
import net.ccbluex.liquidbounce.event.events.NotificationEvent
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.event.events.WorldChangeEvent
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.utils.client.SilentHotbar
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.movement.DirectionalInput
import net.ccbluex.liquidbounce.additions.realSelectedSlot
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.multiplayer.MultiPlayerGameMode
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ServerboundAttackPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket
import net.minecraft.network.protocol.game.ServerboundChatPacket
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemInstance
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import kotlin.math.max
import kotlin.math.min

/**
 * Gapple（GP 版）：低血量自动吃金苹果，带 blink 排队发送、卡位、智能延迟等。
 */
object ModuleGapple : ClientModule("Gapple", GPCategories.ADD_PLUS) {

    private val health by int("Health", 20, 0..40, "HP")
    private val sendDelay by int("SendDelay", 10, 1..10, "ticks")
    private val stuck by boolean("Stuck", false)
    private val stopMove by boolean("StopMove", false)
    private val noCancelC02 by boolean("NoCancelC02", false)
    private val noC02 by boolean("NoC02", false)
    private val autoGapple by boolean("AutoGapple", false)
    private val smartGapple by boolean("SmartGapple", false)
    private val maxSmartDelay by int("MaxSmartDelay", 55, 0..200, "ticks")
    private val progressBar by boolean("ProgressBar", true)
    private val enchanted by boolean("Enchanted", true)

    private val packetQueue = ArrayDeque<Packet<*>>()
    private var queueing = false
    private var blinking = false
    private var c03s = 0
    private var appleSlot = -1
    private var syncedServerSlot = -1
    private var noAppleWarned = false
    private var smartCooldown = 0
    private var smartDelayTicks = 15
    private var lastHealth = 0.0f
    private var lastGappleTime = 0L
    private var suppressReleaseTicks = 0
    private var freezeX = 0.0
    private var freezeY = 0.0
    private var freezeZ = 0.0

    override fun onEnabled() {
        queueing = false
        blinking = false
        packetQueue.clear()
        appleSlot = -1
        c03s = 0
        syncedServerSlot = -1
        noAppleWarned = false
        smartCooldown = 0
        smartDelayTicks = 15
        lastHealth = 0.0f
        lastGappleTime = 0L
        suppressReleaseTicks = 0
        super.onEnabled()
    }

    override fun onDisabled() {
        queueing = false
        val localPlayer = mc.player
        val alive = localPlayer != null && localPlayer.isAlive
        val release = alive && mc.level != null
        stopQueue(release)
        suppressReleaseTicks = 0
        super.onDisabled()
    }

    private val tickHandler = handler<GameTickEvent> {
        if (suppressReleaseTicks > 0) {
            suppressReleaseTicks--
        }

        val localPlayer = mc.player ?: return@handler

        if (mc.level == null || localPlayer.isDeadOrDying || !localPlayer.isAlive) {
            queueing = false
            stopQueue(false)
            return@handler
        }

        if (smartGapple && lastGappleTime != 0L && System.currentTimeMillis() - lastGappleTime > 20000) {
            smartDelayTicks = 15
            lastHealth = 0.0f
            smartCooldown = 0
            lastGappleTime = 0L
        }

        if (localPlayer.health < health) {
            if (!queueing && smartGapple && smartCooldown > 0) {
                smartCooldown--
                return@handler
            }

            if (!queueing) {
                if (smartGapple) {
                    lastHealth = localPlayer.health
                }
                c03s = 0
                appleSlot = findGappleSlot(localPlayer)
            }

            val slot = appleSlot
            if (slot < 0 || slot >= 9) {
                queueing = false
                stopQueue(false)
                if (!noAppleWarned) {
                    logger.info("Gapple: no usable gapple in hotbar; keeping module enabled")
                    EventManager_callNotification()
                    noAppleWarned = true
                }
                return@handler
            }

            noAppleWarned = false

            if (queueing) {
                if (stuck) {
                    freeze(localPlayer)
                }
                if (!blinking) {
                    startQueue(localPlayer)
                }
            } else {
                queueing = true
            }

            syncServerSlot(localPlayer)

            if (c03s >= 32) {
                finishEating(localPlayer)
            } else if (blinking && localPlayer.tickCount % sendDelay == 0) {
                releaseOne()
            }
        } else {
            queueing = false
            if (blinking) {
                stopQueue(true)
            }
            smartCooldown = 0
            lastHealth = 0.0f
        }
    }

    private fun EventManager_callNotification() {
        net.ccbluex.liquidbounce.event.EventManager.callEvent(
            NotificationEvent("Gapple", "快捷栏没有可用的金苹果（检查快捷栏 / Enchanted 设置），模块保持开启", NotificationEvent.Severity.INFO)
        )
    }

    private val movementHandler = handler<MovementInputEvent> { event ->
        if (queueing && stopMove) {
            event.directionalInput = DirectionalInput.NONE
        }
    }

    private val packetHandler = handler<PacketEvent> { event ->
        if (event.origin != TransferOrigin.OUTGOING || event.isCancelled) {
            return@handler
        }

        val packet = event.packet

        if (suppressReleaseTicks > 0 &&
            packet is ServerboundPlayerActionPacket &&
            packet.action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM
        ) {
            event.cancelEvent()
            return@handler
        }

        if (!blinking) {
            return@handler
        }

        if (packet is ServerboundSetCarriedItemPacket) {
            val currentPlayer = mc.player
            val realSlot = if (currentPlayer != null) {
                currentPlayer.inventory.realSelectedSlot
            } else {
                packet.slot
            }

            if (packet.slot != realSlot) {
                event.cancelEvent()
                if (currentPlayer != null) {
                    syncServerSlot(currentPlayer)
                }
                return@handler
            }

            syncedServerSlot = packet.slot
            return@handler
        }

        if (packet is ServerboundContainerClickPacket || packet is ServerboundContainerClosePacket) {
            return@handler
        }

        if ((packet is ServerboundPlayerActionPacket &&
                packet.action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) ||
            packet is ServerboundUseItemPacket
        ) {
            return@handler
        }

        if ((packet is ServerboundAttackPacket || packet is ServerboundPunchPacket) && noCancelC02) {
            val currentPlayer = mc.player
            if (currentPlayer != null) {
                syncServerSlot(currentPlayer)
            }
            return@handler
        }

        when (packet) {
            is ServerboundMovePlayerPacket -> {
                c03s++
                packetQueue.add(packet)
                event.cancelEvent()
            }
            is ServerboundAttackPacket, is ServerboundPunchPacket -> {
                packetQueue.add(packet)
                event.cancelEvent()
            }
            is ServerboundChatPacket,
            is ServerboundChatCommandPacket,
            is ServerboundChatCommandSignedPacket,
            is ServerboundClientCommandPacket,
            -> return@handler
            else -> {
                packetQueue.add(packet)
                event.cancelEvent()
            }
        }
    }

    private val renderHandler = handler<OverlayRenderEvent> { event ->
        if (!progressBar) {
            return@handler
        }

        val showEating = queueing
        val showCooldown = smartCooldown > 0
        if (!showEating && !showCooldown) {
            return@handler
        }

        val context: GuiGraphicsExtractor = event.context
        val x = context.guiWidth() / 2 - 140 / 2
        val y = min(context.guiHeight() - 30, (context.guiHeight() / 2 - 30) + 180)

        val progress = if (showEating) {
            (c03s / 32.0f).coerceIn(0.0f, 1.0f)
        } else {
            (smartCooldown / max(smartDelayTicks, 1).toFloat()).coerceIn(0.0f, 1.0f)
        }

        val filled = (140 * progress).toInt()
        val percent = "${(progress * 100).toInt()}%"
        val color = if (showEating) -12158977 else -24576

        context.fill(x - 3, y - 3, x + 140 + 3, y + 7 + 3, 0x50000000)
        context.fill(x - 2, y - 2, x + 140 + 2, y + 7 + 2, 0x2A000000)
        context.fill(x, y, x + 140, y + 7, -1778384896)
        if (filled > 0) {
            context.fill(x, y, x + filled, y + 7, color)
        }
        context.text(mc.font, percent, x + 140 + 5, y, -1, false)
    }

    private val worldChangeHandler = handler<WorldChangeEvent> {
        queueing = false
        stopQueue(false)
        syncedServerSlot = -1
        smartCooldown = 0
        smartDelayTicks = 15
        lastHealth = 0.0f
        lastGappleTime = 0L
        suppressReleaseTicks = 0
    }

    private fun startQueue(localPlayer: LocalPlayer) {
        packetQueue.clear()
        c03s = 0
        blinking = true
        syncedServerSlot = -1
        syncServerSlot(localPlayer)
        freezeX = localPlayer.x
        freezeY = localPlayer.y
        freezeZ = localPlayer.z
    }

    private fun syncServerSlot(localPlayer: LocalPlayer) {
        val slot = localPlayer.inventory.realSelectedSlot
        if (slot < 0 || slot >= 9 || slot == syncedServerSlot) {
            return
        }
        sendRaw(ServerboundSetCarriedItemPacket(slot))
        syncedServerSlot = slot
    }

    private fun flushQueuedAttacks() {
        if (packetQueue.isEmpty()) {
            return
        }

        val remaining = ArrayDeque<Packet<*>>()
        while (packetQueue.isNotEmpty()) {
            val polled = packetQueue.removeFirstOrNull() ?: break
            if (polled is ServerboundAttackPacket || polled is ServerboundPunchPacket) {
                if (!noC02) {
                    sendRaw(polled)
                }
            } else {
                remaining.add(polled)
            }
        }
        packetQueue.addAll(remaining)
    }

    private fun releaseOne() {
        if (packetQueue.isEmpty()) {
            return
        }
        val polled = packetQueue.removeFirstOrNull() ?: return
        if (polled is ServerboundMovePlayerPacket) {
            c03s = max(0, c03s - 1)
        }
        sendRaw(polled)
    }

    private fun stopQueue(release: Boolean) {
        blinking = false
        if (release) {
            while (packetQueue.isNotEmpty()) {
                val polled = packetQueue.removeFirstOrNull() ?: break
                if (!noC02 || (polled !is ServerboundAttackPacket && polled !is ServerboundPunchPacket)) {
                    if (polled is ServerboundMovePlayerPacket) {
                        c03s = max(0, c03s - 1)
                    }
                    sendRaw(polled)
                }
            }
        } else {
            packetQueue.clear()
        }
        c03s = 0
        syncedServerSlot = -1
    }

    private fun finishEating(localPlayer: LocalPlayer) {
        val apple = appleSlot
        if (apple < 0 || apple >= 9) {
            queueing = false
            stopQueue(true)
            return
        }

        val originalSlot = localPlayer.inventory.realSelectedSlot
        val restoreSlot = if (originalSlot in 0..8) originalSlot else 0

        syncServerSlot(localPlayer)
        flushQueuedAttacks()

        sendRaw(ServerboundSetCarriedItemPacket(apple))
        syncedServerSlot = apple

        clearSilentHotbarState()
        localPlayer.inventory.setSelectedSlot(apple)

        val gameMode: MultiPlayerGameMode? = mc.gameMode
        gameMode?.useItem(localPlayer as Player, InteractionHand.MAIN_HAND)

        suppressReleaseTicks = 2
        localPlayer.stopUsingItem()

        queueing = false
        stopQueue(true)

        sendRaw(ServerboundSetCarriedItemPacket(restoreSlot))
        syncedServerSlot = restoreSlot
        localPlayer.inventory.setSelectedSlot(restoreSlot)
        clearSilentHotbarState()

        lastGappleTime = System.currentTimeMillis()

        if (autoGapple) {
            if (smartGapple) {
                val currentHealth = localPlayer.health
                if (lastHealth > 0.0f) {
                    smartDelayTicks += if (currentHealth > lastHealth) 5 else -5
                    smartDelayTicks = smartDelayTicks.coerceIn(0, maxSmartDelay)
                }
                lastHealth = currentHealth
                smartCooldown = smartDelayTicks
            } else {
                c03s = 0
                appleSlot = findGappleSlot(localPlayer)
            }
        } else {
            enabled = false
        }
    }

    private fun findGappleSlot(localPlayer: LocalPlayer): Int {
        for (slot in 0..8) {
            val item = localPlayer.inventory.getItem(slot)
            if (isGapple(item)) {
                return slot
            }
        }
        return -1
    }

    private fun freeze(localPlayer: LocalPlayer) {
        localPlayer.deltaMovement = Vec3.ZERO
        localPlayer.setPos(freezeX, freezeY, freezeZ)
    }

    private fun sendRaw(packet: Packet<*>) {
        val connection: Connection = mc.connection?.connection ?: return
        runCatching { connection.send(packet, null, true) }
    }

    private fun clearSilentHotbarState() {
        runCatching { SilentHotbar.resetSlot(this@ModuleGapple) }
    }

    private fun isGapple(stack: ItemStack): Boolean {
        return stack.item == Items.GOLDEN_APPLE || (enchanted && stack.item == Items.ENCHANTED_GOLDEN_APPLE)
    }

}
