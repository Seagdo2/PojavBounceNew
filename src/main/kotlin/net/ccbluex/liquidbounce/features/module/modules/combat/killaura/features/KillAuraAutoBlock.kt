/*
 * This file is part of LiquidBounce (https://github.com/CCBlueX/LiquidBounce)
 *
 * Copyright (c) 2015 - 2026 CCBlueX
 *
 * LiquidBounce is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LiquidBounce is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LiquidBounce. If not, see <https://www.gnu.org/licenses/>.
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.killaura.features

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.ccbluex.liquidbounce.config.types.group.ToggleableValueGroup
import net.ccbluex.liquidbounce.config.types.list.Tagged
import net.ccbluex.liquidbounce.config.utils.percentageChance
import net.ccbluex.liquidbounce.event.events.BlinkPacketEvent
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.PacketEvent
import net.ccbluex.liquidbounce.event.events.TransferOrigin
import net.ccbluex.liquidbounce.event.events.WorldChangeEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.blink.BlinkManager
import net.ccbluex.liquidbounce.features.module.modules.combat.ModuleSwordBlock
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.RaycastMode.TRACE_ALL
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.RaycastMode.TRACE_NONE
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.RaycastMode.TRACE_ONLYENEMY
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.range
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.raycast
import net.ccbluex.liquidbounce.features.module.modules.combat.killaura.ModuleKillAura.targetTracker
import net.ccbluex.liquidbounce.features.module.modules.render.debug.debugParameter
import net.ccbluex.liquidbounce.utils.aiming.RotationManager
import net.ccbluex.liquidbounce.utils.aiming.data.Rotation
import net.ccbluex.liquidbounce.utils.client.isBlocksAttacksExisting
import net.ccbluex.liquidbounce.utils.network.releaseUsingItemInTickLoop
import net.ccbluex.liquidbounce.utils.network.sendHeldItemChange
import net.ccbluex.liquidbounce.utils.network.sendSwapItemWithOffhand
import net.ccbluex.liquidbounce.utils.combat.shouldBeAttacked
import net.ccbluex.liquidbounce.utils.entity.box
import net.ccbluex.liquidbounce.utils.entity.interactBlock
import net.ccbluex.liquidbounce.utils.entity.interactBlockLikeVanilla
import net.ccbluex.liquidbounce.utils.entity.interactEntity
import net.ccbluex.liquidbounce.utils.entity.interactEntityLikeVanilla
import net.ccbluex.liquidbounce.utils.entity.isBlockingServerside
import net.ccbluex.liquidbounce.utils.entity.isSlowDueToUsingItem
import net.ccbluex.liquidbounce.utils.entity.rotation
import net.ccbluex.liquidbounce.utils.entity.squaredBoxedDistanceTo
import net.ccbluex.liquidbounce.utils.entity.useItem
import net.ccbluex.liquidbounce.utils.entity.useItemStrict
import net.ccbluex.liquidbounce.utils.input.InputTracker.isPressedOnAny
import net.ccbluex.liquidbounce.utils.item.isSword
import net.ccbluex.liquidbounce.utils.math.firstHit
import net.ccbluex.liquidbounce.utils.math.fma
import net.ccbluex.liquidbounce.utils.math.sq
import net.ccbluex.liquidbounce.utils.raytracing.findEntityInCrosshair
import net.ccbluex.liquidbounce.utils.raytracing.hasLineOfSight
import net.ccbluex.liquidbounce.utils.raytracing.traceFromPlayer
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemUseAnimation
import net.minecraft.world.phys.HitResult
import kotlin.jvm.optionals.getOrNull

object KillAuraAutoBlock : ToggleableValueGroup(ModuleKillAura, "AutoBlocking", false) {

    private val blockMode by enumChoice("BlockMode", BlockMode.INTERACT)
    /**
     * This options means to simulate vanilla use item action.
     * If the effective hand (item) is [InteractionHand.OFF_HAND],
     * It tries the main hand then offhand.
     */
    private val simulateVanillaUse by boolean("SimulateVanillaUse", true)
    private val unblockMode by enumChoice("UnblockMode", UnblockMode.STOP_USING_ITEM)

    private val reblockTicksRange by intRange(
        "Reblock", 0..0, 0..3, "ticks", aliases = listOf("TickOn")
    ).onChanged { range ->
        reblockTicks = range.random()
    }
    private val pauseOnUnblockTicksRange by intRange(
        "PauseOnUnblock", 0..0, 0..3, "ticks", aliases = listOf("TickOff")
    ).onChanged { range ->
        pauseOnUnblockTicks = range.random()
    }

    var reblockTicks: Int = reblockTicksRange.random()
    var pauseOnUnblockTicks: Int = pauseOnUnblockTicksRange.random()

    private val chance = percentageChance("Chance", 100f)

    // ---------------------------------------------------------------- BlockHit（Vape 26.2 移植）
    private val blockHitMode by enumChoice("BlockHitMode", BlockHitMode.AUTO)
    /** 出手后隔几 tick 补格挡（对应 Vape 的 reBlockDelay）。 */
    private val blockHitReblock by int("BlockHitReblock", 1, 0..6, "ticks")
    /** Lag 模式额外的延迟 tick（模拟 lag / blink 的回补间隔）。 */
    private val blockHitLagExtra by int("BlockHitLagExtra", 2, 0..6, "ticks")
    /** 只有手里是剑才执行 BlockHit 逻辑（对齐 Vape 的 onlySword）。 */
    private val blockHitOnlySword by boolean("BlockHitOnlySword", true)
    /** 目标角度门限（度），对齐 Vape 的 targetAngle。 */
    private val blockHitTargetAngle by float("BlockHitTargetAngle", 90f, 0f..180f)
    /** 目标距离门限（格），对齐 Vape 的 targetDistance。 */
    private val blockHitTargetDistance by float("BlockHitTargetDistance", 3.5f, 1f..6f)
    val blink by int("Blink", 0, 0..10, "ticks")

    private val prioritizeBlocking by boolean("PrioritizeBlocking", true)
    val onScanRange by boolean("OnScanRange", true)

    /**
     * Check if we are in danger by going through all possible targets and checking if they are looking at us.
     */
    private object OnlyWhenInDanger : ToggleableValueGroup(this, "OnlyWhenInDanger", false) {
        private val tolerance by float("Tolerance", 0.3f, 0f..1f, "blocks")
        private val forceActiveRange by floatRange("ForceActiveRange", 0f..1f, 0f..6f)

        fun isInDanger(): Boolean {
            return this.enabled && targetTracker.targets().any { target ->
                val interactionRange = range.interactionRange.toDouble()
                if (player.squaredBoxedDistanceTo(target) > interactionRange.sq()) {
                    return@any false
                }

                val eyes = target.eyePosition
                val lookEnd = eyes.fma(interactionRange, target.rotation.directionVector)
                val toleratedBox = player.box.inflate(tolerance.toDouble())
                val hitPosition = toleratedBox.firstHit(eyes, lookEnd) ?: return@any false
                val distance = eyes.distanceTo(hitPosition)

                distance in forceActiveRange ||
                    distance <= range.interactionThroughWallsRange ||
                    distance <= interactionRange && hasLineOfSight(eyes, hitPosition, target)
            }
        }
    }

    init {
        tree(OnlyWhenInDanger)
    }

    /** For 1.9~1.21.4 protocol on 1.8 server, server will send a shield to your offhand on using item */
    private val assumeShield by boolean("AssumeShield", false)

    internal var blockingTicks = 0 // GP: 供 BlockRate 读取

    /**
     * Enforces the blocking state on the Input
     *
     * todo: fix open screen affecting this
     * @see net.minecraft.client.Minecraft.handleKeybinds
     */
    var enforcedBlockingHand: InteractionHand? = null
        set(value) {
            debugParameter("EnforcedBlockingHand") { value }
            debugParameter(if (value != null) {
                "Block Age"
            } else {
                "Unblock Age"
            }) { player.tickCount }

            field = value
        }

    /**
     * Set while AutoBlock blocks or fakes blocking, and kept between unblocking and blocking again around a hit.
     */
    private var wantsBlockPose = false

    /**
     * Whether the sword is drawn in the block pose, blocking or not: a sword that can block by itself, or one that
     * SwordBlock draws for the shield it blocks with.
     */
    val showsBlockPose: Boolean
        get() = wantsBlockPose && running &&
            (player.mainHandItem.useAnimation == ItemUseAnimation.BLOCK || ModuleSwordBlock.running)

    val shouldUnblockToHit
        get() = unblockMode != UnblockMode.NONE

    val blockImmediate
        get() = reblockTicks == 0

    var hasBlockedSinceAttack = false

    private var isInDanger = false

    /**
     * This will decrease our CPS and prioritize blocking.
     */
    val isPrioritizingBlocking: Boolean
        get() {
            // Fixes the deadlock caused by [startBlocking]
            if (player.isUsingItem) {
                hasBlockedSinceAttack = true
            }

            // Check if we cannot prioritize blocking
            if (!running || !prioritizeBlocking || blockMode == BlockMode.FAKE || findBlockableHand() == null) {
                return false
            }

            // If we haven't blocked, and we are in danger, prioritize blocking
            return !hasBlockedSinceAttack && (!OnlyWhenInDanger.enabled || isInDanger)
        }

    override fun onDisabled() {
        this.stopBlocking()
        this.hasBlockedSinceAttack = false
        this.isInDanger = false
        super.onDisabled()
    }

    /**
     * Make it seem like the player is blocking.
     */
    fun makeSeemBlock() {
        if (!running) {
            return
        }

        wantsBlockPose = true
    }

    /**
     * Starts blocking.
     */
    @Suppress("ReturnCount", "CognitiveComplexMethod")
    fun startBlocking(): Boolean {
        if (!running) {
            return false
        }

        if (OnlyWhenInDanger.enabled && !isInDanger) {
            this.stopBlocking()
            return false
        }

        if (player.isUsingItem) {
            hasBlockedSinceAttack = true
            return false
        }

        if (!chance.asBoolean) {
            return false
        }

        if (blockMode == BlockMode.BLOCKHIT) {
            return startBlockingBlockHit()
        }

        val blockHand = findBlockableHand() ?: return false
        val rotation = RotationManager.currentRotation ?: player.rotation
        debugParameter("BlockHand") { blockHand }

        when (blockMode) {
            BlockMode.INTERACT -> if (interactWithFacing(rotation, blockHand)) {
                reblockTicks = reblockTicksRange.random()
                wantsBlockPose = true
                enforcedBlockingHand = blockHand
                hasBlockedSinceAttack = true
                return true
            }
            BlockMode.FAKE -> {
                wantsBlockPose = true
                return false
            }
            else -> { }
        }

        // Interact with the item in the block hand
        if (genericUseItem(rotation, blockHand)) {
            reblockTicks = reblockTicksRange.random()
            enforcedBlockingHand = blockHand
            hasBlockedSinceAttack = true
        }

        wantsBlockPose = true
        return true
    }

    // ---------------------------------------------------------------- BlockHit 实现

    /** Predict 模式：攻击包发出前先举手。 */
    val isBlockHitPredict: Boolean
        get() = enabled && running && blockMode == BlockMode.BLOCKHIT &&
            blockHitMode == BlockHitMode.PREDICT

    /** 当前是否 BlockHit 模式（供 clicker 判断时序）。 */
    val isBlockHitMode: Boolean
        get() = blockMode == BlockMode.BLOCKHIT

    /**
     * BlockHit 的补格挡：只在"刚出过手"之后补，不做无脑长按。
     *
     * <p>返回 true 表示本 tick 真的把格挡举起来了；`reblockTicks` 会被写成该子模式对应的值，
     * 让上层 `ticksSinceLastClick >= reblockTicks` 的判定沿用同一套节奏。
     */
    private fun startBlockingBlockHit(): Boolean {
        if (blockHitOnlySword && !player.mainHandItem.isSword) {
            return false
        }
        // 目标角度/距离门控：目标不在范围内就别举手（对齐 Vape 的 targetAngle/targetDistance）
        val target = targetTracker.target ?: return false
        if (player.distanceTo(target) > blockHitTargetDistance) {
            return false
        }
        val toTarget = target.position().add(0.0, target.bbHeight * 0.5, 0.0).subtract(player.eyePosition)
        if (toTarget.lengthSqr() > 1.0E-6) {
            val look = player.lookAngle
            val dot = (look.x * toTarget.x + look.y * toTarget.y + look.z * toTarget.z) / toTarget.length()
            val angle = Math.toDegrees(kotlin.math.acos(dot.coerceIn(-1.0, 1.0)))
            if (angle > blockHitTargetAngle) {
                return false
            }
        }

        // Manual：只有玩家自己按着右键才补
        if (blockHitMode == BlockHitMode.MANUAL && !mc.options.keyUse.isPressedOnAny) {
            return false
        }

        // 已经举着就不用再举（hasBlockedSinceAttack 在 startBlocking 开头会被置 true）
        if (player.isUsingItem) {
            hasBlockedSinceAttack = true
            return false
        }

        val blockHand = findBlockableHand() ?: return false
        val rotation = RotationManager.currentRotation ?: player.rotation

        reblockTicks = when (blockHitMode) {
            BlockHitMode.LAG -> blockHitReblock + blockHitLagExtra
            BlockHitMode.PREDICT -> 0
            else -> blockHitReblock
        }

        if (genericUseItem(rotation, blockHand)) {
            enforcedBlockingHand = blockHand
            wantsBlockPose = true
            hasBlockedSinceAttack = true
            return true
        }
        return false
    }

    private var flushTicks = 0

    @Suppress("unused")
    private val gameTickHandler = handler<GameTickEvent> {
        flushTicks++

        if (enforcedBlockingHand != null) {
            blockingTicks++
        }

        isInDanger = OnlyWhenInDanger.isInDanger()
        debugParameter("IsInDanger") { isInDanger }
        debugParameter("blockingTicks") { blockingTicks }
        debugParameter("isBlocking") { player.isBlocking }
        debugParameter("isUsingItem") { player.isUsingItem }
        debugParameter("isSlowDueToUsingItem") { player.isSlowDueToUsingItem }
        debugParameter("isBlockingServerside") { player.isBlockingServerside }
    }

    @Suppress("unused")
    private val worldChangeHandler = handler<WorldChangeEvent> {
        enforcedBlockingHand = null
    }

    @Suppress("unused")
    private val blinkHandler = handler<BlinkPacketEvent> { event ->
        if (event.origin != TransferOrigin.OUTGOING) {
            return@handler
        }

        fun flush(reason: String) {
            debugParameter("Flush") { flushTicks }
            debugParameter("Flush Reason") { reason }
            flushTicks = 0
        }

        when {
            // Not blocking
            !showsBlockPose -> flush("Not blocking")

            // Start blocking
            enforcedBlockingHand != null || event.packet is ServerboundUseItemPacket -> flush("Start blocking")

            // Timeout reached
            flushTicks >= blink -> flush("Timed out")

            // Start to queue
            else -> event.action = BlinkManager.Action.QUEUE
        }
    }

    fun stopBlocking(pauses: Boolean = false): Boolean {
        if (!pauses) {
            wantsBlockPose = false

            if (mc.options.keyUse.isPressedOnAny) {
                return false
            }
        }

        // We do not want the player to stop eating or else.
        // Only when he blocks or AutoBlock owns the use action.
        if (enforcedBlockingHand == null && !player.isBlockingServerside) {
            return false
        }

        pauseOnUnblockTicks = pauseOnUnblockTicksRange.random()

        return when (unblockMode) {
            UnblockMode.STOP_USING_ITEM -> {
                interaction.releaseUsingItemInTickLoop()
                enforcedBlockingHand = null
                true
            }

            // Not working when blocking with offhand
            UnblockMode.CHANGE_SLOT -> {
                val currentSlot = player.inventory.selectedSlot
                val nextSlot = (currentSlot + 1) % 9
                network.sendHeldItemChange(nextSlot)
                network.sendHeldItemChange(currentSlot)
                if (enforcedBlockingHand == InteractionHand.MAIN_HAND) {
                    enforcedBlockingHand = null
                    true
                } else {
                    false
                }
            }

            // Not working when server doesn't have offhand
            UnblockMode.SWAP_HAND -> {
                network.sendSwapItemWithOffhand()
                network.sendSwapItemWithOffhand()
                enforcedBlockingHand = null
                true
            }

            UnblockMode.NONE -> if (!pauses) {
                interaction.releaseUsingItemInTickLoop()
                enforcedBlockingHand = null
                true
            } else {
                false
            }
        }
    }

    @Suppress("unused")
    private val changeSlot = handler<PacketEvent> { event ->
        val packet = event.packet

        if ((packet is ServerboundSetCarriedItemPacket &&
            enforcedBlockingHand == InteractionHand.MAIN_HAND) ||
            (packet is ServerboundPlayerActionPacket &&
            packet.action === ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND)
        ) {
            wantsBlockPose = false
            enforcedBlockingHand = null
        }
    }

    /**
     * Interact with the block or entity in front of the player.
     *
     * @param rotation Raycast using the current rotation
     * and find a block or entity that should be interacted with
     * @return if successfully started blocking
     */
    private fun interactWithFacing(rotation: Rotation, blockHand: InteractionHand): Boolean {
        val entityHitResult =
            findEntityInCrosshair(range.interactionRange.toDouble(), rotation, predicate = {
                when (raycast) {
                    TRACE_NONE -> false
                    TRACE_ONLYENEMY -> it.shouldBeAttacked()
                    TRACE_ALL -> true
                }
            })
        val entity = entityHitResult?.entity

        if (entity != null) {
            return if (simulateVanillaUse) {
                // Interact with entity. Vanilla blocking action won't trigger swing.
                val result = interactEntityLikeVanilla(entity, entityHitResult, rotation = rotation) ?: return false
                result.isUseItemSuccess && result.hand == blockHand
            } else {
                interactEntity(entity, entityHitResult, hand = blockHand) is InteractionResult.Success
            }
        }

        val hitResult = traceFromPlayer(rotation)

        // Facing neither entity nor block -> call `useItem`
        return if (hitResult.type != HitResult.Type.BLOCK) {
            genericUseItem(rotation, blockHand)
        } else {
            if (simulateVanillaUse) {
                val result = interactBlockLikeVanilla(hitResult, rotation = rotation) ?: return false
                result.isUseItemSuccess && result.hand == blockHand
            } else {
                interactBlock(hitResult, hand = blockHand) is InteractionResult.Success
            }
        }
    }

    /**
     * Successfully started to block (e.g. sword/shield) -> useItem Success
     */
    private fun genericUseItem(rotation: Rotation, blockHand: InteractionHand): Boolean {
        return if (simulateVanillaUse) {
            val useItemResult = useItemStrict(rotation.yRot, rotation.xRot)
            useItemResult != null && useItemResult.hand == blockHand
        } else {
            useItem(blockHand, rotation.yRot, rotation.xRot) is InteractionResult.Success
        }
    }

    /**
     * @return the first hand can be used to block
     */
    private fun findBlockableHand() = InteractionHand.entries.find {
        val itemStack = player.getItemInHand(it)
        // 1.21.4 swords or normal shields
        itemStack.useAnimation == ItemUseAnimation.BLOCK
            && itemStack.isItemEnabled(world.enabledFeatures())
            && !player.cooldowns.isOnCooldown(itemStack)
    } ?: if (assumeShield && !isBlocksAttacksExisting && player.mainHandItem.isSword) {
        InteractionHand.MAIN_HAND
    } else {
        null
    }

    enum class BlockMode(override val tag: String) : Tagged {
        BASIC("Basic"),
        INTERACT("Interact"),
        FAKE("Fake"),

        /**
         * 【NEW】BladeHit —— 移植自 Vape 26.2 的 `gg.vape.module.combat.BlockHit`。
         *
         * <p>与 Basic 的区别：Basic 是"能举就举着"，BlockHit 是"每次出手打断一次格挡、随后按
         * 子模式补回来"。四种子模式对应原版的 Manual / Auto / Lag / Predict。
         */
        BLOCKHIT("BlockHit"),
    }

    /**
     * BlockHit 子模式（对齐 Vape 26.2 BlockHit 的 `mode` 设置）：
     * - Manual  只有玩家自己按着右键时才补格挡
     * - Auto    出手后立刻补（按 Reblock 的 tick 数）
     * - Lag     出手后延迟补，模拟一次 lag/blink 后回补
     * - Predict 在攻击包发出**之前**就把格挡举起来（服务端看到的是"先格挡再命中"）
     */
    enum class BlockHitMode(override val tag: String) : Tagged {
        MANUAL("Manual"),
        AUTO("Auto"),
        LAG("Lag"),
        PREDICT("Predict"),
    }

    enum class UnblockMode(override val tag: String) : Tagged {
        STOP_USING_ITEM("StopUsingItem"),
        CHANGE_SLOT("ChangeSlot"),
        SWAP_HAND("SwapHand"),
        NONE("None"),
    }

}
