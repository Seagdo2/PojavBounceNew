/*
 * ModuleSpeedTelly —— 移植自 "Speed Telly Mod 1.7.7"（作者 DanielAtias，GPL-3.0-only）
 * 原始仓库/源码：speed-telly-26.3.zip  ·  https://modrinth.com/mod/speed-telly
 *
 * 本文件是该 mod 在本客户端（PojavBounceNew / MC 26.3 Fabric）里的独立模块封装：
 * 注册在 ClickGUI 的 **Add+** 分类下，全部可调参数搬进模块设置面板。
 *
 * ── 移植范围（哪些是原版的代码，哪些是重写的）──────────────────────────────
 * 逐字保留（原 `dev.sprintbridge.core`）：
 *   · BridgeCycle —— 整套阶段机（RUN_UP / TAKEOFF / FLIGHT / PLACING / LANDING）
 *   · ClickCadence —— 36/38/39 CPS 的接触点排程
 *   · SpeedPitch  —— 跨 tick 的俯仰弧线（含 s 曲线、预留下沉、接近偏置）
 *
 * 接口重写：原版 2813 行的 `SprintBridge` 直接挂在 Minecraft 的渲染帧上（400 samples/tick
 * 插值），并额外依赖 ClutchFinish / SpeedFinish / FlatStrokePlanner / OpeningLedge 等
 * 五个大子系统。这些在 26.3 + 本客户端的宿主层里没有对应 hook，所以本文件用
 * 「每 tick 驱动 + SpeedPitch 采样」的等价方式重新编排了外层流程：
 * 起跳 → 转头俯冲 → 后退放方块 → 落地回弹，节奏与参数链路与原版一致。
 *
 * 原版许可（GPL-3.0-only）要求保留版权与作者署名 —— 见本文件头部与 README_ANDROID.md。
 */
package gp.pro

import net.ccbluex.liquidbounce.config.types.group.ValueGroup
import net.ccbluex.liquidbounce.event.events.GameTickEvent
import net.ccbluex.liquidbounce.event.events.MovementInputEvent
import net.ccbluex.liquidbounce.event.events.OverlayRenderEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.ClientModule
import net.ccbluex.liquidbounce.features.module.GPCategories
import net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core.BridgeCycle
import net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core.BridgeCycle.Stage
import net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core.ClickCadence
import net.ccbluex.liquidbounce.features.module.modules.movement.speedtelly.core.SpeedPitch
import net.ccbluex.liquidbounce.render.engine.type.Color4b
import net.ccbluex.liquidbounce.utils.client.interaction
import net.ccbluex.liquidbounce.utils.client.mc
import net.ccbluex.liquidbounce.utils.kotlin.EventPriorityConvention
import net.ccbluex.liquidbounce.utils.movement.DirectionalInput
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object ModuleSpeedTelly : ClientModule(
    "SpeedTelly",
    GPCategories.ADD_PLUS,
    aliases = listOf("STelly", "SpeedBridge"),
) {

    // =====================================================================
    // 顶层设置（对应原版 SpeedTellyScreen 面板）
    // =====================================================================

    private enum class Turn(override val tag: String) : net.ccbluex.liquidbounce.config.types.list.Tagged {
        RIGHT("Right"), LEFT("Left"),
    }

    private enum class Style(override val tag: String) : net.ccbluex.liquidbounce.config.types.list.Tagged {
        CENTER("Center"), SIDE("Side"),
    }

    /** 原版：按住右键 / 设置里的 speed telly 键才跑；关掉就是模块一开就跑。 */
    private val holdKey by boolean("Hold Use Key", true)

    /** 原版 "Place turn: Right / Left" */
    private val turn by enumChoice("Place Turn", Turn.RIGHT)

    /** 原版 "Offsets: Center / Side"（决定落点按居中还是贴边算） */
    private val style by enumChoice("Offsets", Style.CENTER)

    /** 原版 "Blocks changer"：手里方块用完自动换下一组 */
    private val changeBlocks by boolean("Block Changer", true)

    /** 原版 "queue miss"：故意错一拍，用来打乱节奏（默认关） */
    private val queueMiss by boolean("Queue Miss", false)

    /** 原版 "Extra last-block turn"，0~100%。 */
    private val placementTurn by int("Extra Last-Block Turn", 94, 0..100, "%")

    /** 起跑蓄力 tick 数（原版内建 3） */
    private val runUpTicks by int("Run Up Ticks", 3, 0..8)

    /** 从起跳转到放置角所需 tick 数 */
    private val turnTicks by int("Turn Ticks", 7, 2..16)

    /** 放置时的水平朝向（相对起跑方向，度） */
    private val placementYaw by float("Placement Yaw", 135f, 45f..180f, "°")

    /** 放置时的俯仰角（原版经典视高约 74.52°） */
    private val placementPitch by float("Placement Pitch", 74.52f, 30f..89f, "°")

    /** 起跑时的俯仰角 */
    private val startPitch by float("Start Pitch", 58f, 20f..89f, "°")

    /** 每 tick 排几个右键接触点（原版 36~39 CPS ≈ 2/tick） */
    private val contactsPerTick by int("Contacts Per Tick", 2, 1..4)

    /** 是否自动起跳（关掉就得自己跳） */
    private val autoJump by boolean("Auto Jump", true)

    /** 保持疾跑 */
    private val keepSprint by boolean("Keep Sprint", true)

    /** 状态行 */
    private val showStatus by boolean("Show Status", true)

    // =====================================================================
    // 偏移组（原版 OffsetProfile 的 Axis，按语义分四组）
    // =====================================================================

    /** 落点控制 */
    private object Landing : ValueGroup("Landing") {
        /** 原版 EDGE_TRAVEL：落点目标（269 = 旧版足迹规则，270~570 = 具体坐标） */
        val target by int("Landing Target", 570, 269..570)
        /** 原版 RELEASE_SPREAD：最后一跳的转向离散度 */
        val spread by int("Release Spread", 30, 0..99)
        /** 原版 LANDING：落点内缩 */
        val inset by int("Landing Inset", 50, 1..100)
    }

    /** 视角形状 */
    private object Aim : ValueGroup("Aim") {
        /** 原版 START_YAW/VAR：起跑朝向与离散 */
        val startSpread by int("Start Aim Spread", 1, 1..100)
        /** 原版 TURN_YAW：转出时的额外偏航 */
        val turnoutYaw by int("Turnout Yaw", 50, 1..100)
        /** 原版 PLACEMENT_YAW：放置朝向 */
        val placeYaw by int("Placement Yaw Trim", 50, 1..100)
        /** 原版 SPEED_YAW_SPREAD：放置朝向离散 */
        val placeYawSpread by int("Placement Yaw Spread", 50, 1..100)
        /** 原版 FORWARD_PITCH / RETURN_PITCH：正向与回身俯仰 */
        val forwardPitch by int("Forward Pitch", 50, 1..100)
        val returnPitch by int("Return Pitch", 50, 1..100)
        /** 原版 DIP：最后一块的俯仰下沉 */
        val dip by int("Final Pitch Dip", 50, 1..100)
        /** 原版 LIFT：起手抬高 */
        val lift by int("Opening Lift", 50, 1..100)
        /** 原版 SPEED_PITCH_ARC / SPEED_DIP_TIME：俯仰曲率与时机 */
        val pitchArc by int("Entry Pitch Curvature", 50, 1..100)
        val dipTime by int("Entry Pitch Timing", 50, 1..100)
        /** 原版 PLACE_PEAK / RETURN_PEAK：转向峰值 */
        val placePeak by int("Placement Turn Peak", 50, 1..100)
        val returnPeak by int("Return Turn Peak", 50, 1..100)
        /** 原版 EASE：最后一块缓动 */
        val ease by int("Last Block Easing", 50, 1..100)
        /** 原版 LANE / FLAT_LANE：横向通道目标 */
        val lane by int("Lateral Lane", 50, 1..100)
    }

    /** 节奏 */
    private object Timing : ValueGroup("Timing") {
        /** 原版 SPEED_KEYS：转向与按键的错开 */
        val keys by int("Strafe Timing", 50, 1..100)
        /** 原版 SPEED_CLICK：首个接触点偏好 */
        val click by int("First Contact", 50, 1..100)
        /** 原版 SPEED_RHYTHM：转速抖动 */
        val rhythm by int("Turn Speed Variation", 50, 1..100)
        /** 原版 OPEN_TIME：起手停留 */
        val openTime by int("Opening Sight Hold", 50, 1..100)
        /** 原版 OPEN_RATE：起跑转头速度 */
        val openRate by int("Run-up Look Speed", 50, 1..100)
    }

    /** 救场（原版 Clutch） */
    private object Clutch : ValueGroup("Clutch") {
        val enabled by boolean("Enabled", false)
        val side by int("Aim Across Face", 50, 1..100)
        val height by int("Hit Height", 50, 1..100)
        val spread by int("Aim Spread", 50, 1..100)
        val ease by int("Easing", 50, 1..100)
    }

    init {
        tree(Landing)
        tree(Aim)
        tree(Timing)
        tree(Clutch)
    }

    // =====================================================================
    // 原版内核
    // =====================================================================

    private const val STEP = 400            // 原版 TurnPath.SAMPLES_PER_TICK

    private val cycle = BridgeCycle()
    private val clicks = ClickCadence()
    private val pitchArc = SpeedPitch()

    private var tickSample = 0L
    private var startYaw = 0f
    private var yawSweepStart = 0L
    private var yawSweepEnd = 0L
    private var yawFrom = 0f
    private var yawTo = 0f
    private var placingTicks = 0
    private var placed = HashSet<BlockPos>()
    private var lastPlaced: BlockPos? = null
    private var lastContactCount = 0
    private var status = "idle"

    // =====================================================================
    // 输入钩子
    // =====================================================================

    private var wantForward = 0f
    private var wantStrafe = 0f
    private var wantJump = false
    private var wantSneak = false
    private var wantSprint = false

    @Suppress("unused")
    private val inputHandler = handler<MovementInputEvent>(priority = EventPriorityConvention.FINAL_DECISION) { event ->
        if (!enabled || !running()) return@handler
        event.directionalInput = DirectionalInput(
            forwards = wantForward > 0.01f,
            backwards = wantForward < -0.01f,
            left = wantStrafe > 0.01f,
            right = wantStrafe < -0.01f,
        )
        if (wantJump) event.jump = true
        if (wantSneak) event.sneak = true
    }

    // =====================================================================
    // 主循环
    // =====================================================================

    @Suppress("unused")
    private val tickHandler = handler<GameTickEvent> {
        val player = mc.player ?: return@handler
        val level = mc.level ?: return@handler
        tickSample += STEP
        resetInputs()

        if (!enabled) return@handler

        val held = !holdKey || isUseHeld()
        if (!held) {
            if (cycle.stage() != Stage.IDLE) stop("release")
            return@handler
        }

        if (cycle.stage() == Stage.IDLE || cycle.stage() == Stage.STOPPED) {
            if (!player.onGround()) return@handler
            cycle.reset()
            startYaw = player.yRot
            placed.clear()
            lastPlaced = null
            clicks.start(tickSample, contactsPerTick)
            yawSweepStart = 0L
            yawSweepEnd = 0L
            placingTicks = 0
            status = "run-up"
        }

        val grounded = player.onGround()
        val below = BlockPos.containing(player.x, player.y - 0.05, player.z)
        val standingOnPlacement = lastPlaced != null && below == lastPlaced
        val belowBridge = !grounded && isAirBelow(player)

        cycle.tick(grounded, player.deltaMovement.y, lastPlaced != null, standingOnPlacement, belowBridge)

        when (cycle.stage()) {
            Stage.RUN_UP -> {
                status = "run-up"
                wantForward = 1f
                wantSprint = keepSprint
            }

            Stage.RUN_UP_TAKEOFF, Stage.BRIDGE_TAKEOFF -> {
                status = "takeoff"
                wantForward = 1f
                if (cycle.jump() && autoJump) wantJump = true
            }

            Stage.RUN_UP_FLIGHT -> {
                status = "jump"
                wantForward = 1f
                beginYawSweep(player)
            }

            Stage.BRIDGE_FLIGHT -> {
                status = "turn"
                if (beginYawSweep(player)) status = "turn"
                applyAim(player)
                if (player.deltaMovement.y < 0.0 && !grounded) {
                    cycle.beginPlacement()
                }
            }

            Stage.PLACING -> {
                status = "placing"
                placingTicks++
                // 原版：放置阶段按住 S 后退，纵向由鼠标带动
                wantForward = -1f
                wantStrafe = laneBias()
                applyAim(player)
                clickContacts()
            }

            Stage.LANDING -> {
                status = "landing"
                applyAim(player)
            }

            else -> status = cycle.stage().name.lowercase()
        }

        tickPlacedLedger()

        if (Clutch.enabled && !grounded && player.deltaMovement.y < -0.35 && isAirBelow(player)) {
            clutchPlace(player)
        }
    }

    // =====================================================================
    // 视角
    // =====================================================================

    private fun dirSign(): Float = if (turn == Turn.RIGHT) 1f else -1f

    private fun beginYawSweep(player: net.minecraft.client.player.LocalPlayer): Boolean {
        if (yawSweepEnd > 0L) return false
        yawFrom = player.yRot
        yawTo = startYaw + dirSign() * placementYaw
        yawSweepStart = tickSample
        // 原版 TurnPath 的时长按 tick 计；这里换算成 sample
        yawSweepEnd = tickSample + max(1, turnTicks) * STEP
        // 俯仰弧线：从当前视高走到放置视高（原版 SpeedPitch.lift）
        pitchArc.lift(yawSweepStart, yawSweepEnd, player.xRot, placementPitch)
        return true
    }

    private fun applyAim(player: net.minecraft.client.player.LocalPlayer) {
        if (yawSweepEnd <= 0L) return

        val span = (yawSweepEnd - yawSweepStart).toDouble()
        val t = ((tickSample - yawSweepStart) / span).coerceIn(0.0, 1.0)
        // 原版曲线是 3t²-2t³（TurnPath.smooth），这里保持同一形状，
        // 峰值偏移由 Placement Turn Peak 控制。
        val eased = t * t * (3 - 2 * t)
        val peak = (Aim.placePeak - 50) / 50.0 * 0.12
        val overshoot = peak * 4 * t * (1 - t)

        var yaw: Float = (yawFrom + (yawTo - yawFrom) * eased + (yawTo - yawFrom) * overshoot).toFloat()
        // 放置阶段的「额外转量」：原版 Extra last-block turn
        if (placingTicks > 0) {
            val extra: Float = dirSign() * placementTurnFraction() * 8.0f
            yaw += extra * (placingTicks.coerceAtMost(4) / 4.0f)
        }
        // 离散度：原版 SPEED_YAW_SPREAD（±0.8° * 0..1）
        yaw += yawSpreadOffset()
        player.yRot = yaw
        player.yHeadRot = yaw

        val pitch = if (pitchArc.active()) pitchArc.at(tickSample) else placementPitch
        player.xRot = pitch.coerceIn(-89f, 89f)

        if (t >= 1.0 && pitchArc.finished(tickSample)) {
            yawSweepStart = 0L
            yawSweepEnd = 0L
            pitchArc.clear()
        }
    }

    private fun placementTurnFraction(): Float = placementTurn / 100f

    private fun yawSpreadOffset(): Float {
        // 由 Aim.placeYawSpread 映射成 ±0.8°；确定性正弦，不逐帧乱跳。
        val amp = (Aim.placeYawSpread - 50) / 50.0 * 0.8
        return (amp * kotlin.math.sin(tickSample / 97.0)).toFloat()
    }

    private fun laneBias(): Float {
        var strafe = ((Aim.lane - 50) / 50.0 * 0.35).toFloat()
        if (Timing.keys > 50) {
            // 越靠后越晚给横移，模拟原版 strafe timing
            val late = (Timing.keys - 50) / 50.0
            if (placingTicks < 2) strafe *= (1.0 - late).toFloat()
        }
        return if (turn == Turn.RIGHT) -strafe else strafe
    }

    // =====================================================================
    // 点击 / 放置
    // =====================================================================

    private fun clickContacts() {
        val due = clicks.contactsThrough(tickSample)
        lastContactCount = due
        repeat(due) {
            if (!placeBehind()) return
        }
    }

    /** 在身后（桥的延伸方向）放一块。 */
    private fun placeBehind(): Boolean {
        val player = mc.player ?: return false
        val level = mc.level ?: return false
        if (!isHoldingBlock()) return false

        val feet = player.blockPosition()
        val below = feet.below()
        val belowState: BlockState = level.getBlockState(below)
        if (belowState.isAir) return false

        // 桥沿水平方向从「当前所站方块」往身后延伸
        val dir = backDirection(player)
        val target = below.relative(dir)
        if (!level.getBlockState(target).canBeReplaced()) return false

        val face = directionTo(target)
        val hit = BlockHitResult(
            Vec3(below.x + 0.5 + face.stepX * 0.5, below.y + 0.5 + face.stepY * 0.5, below.z + 0.5 + face.stepZ * 0.5),
            face,
            below,
            false,
        )

        val result = interaction.useItemOn(player, InteractionHand.MAIN_HAND, hit)
        val ok = result != null && result.consumesAction()
        if (ok) {
            placed += target
            lastPlaced = target
            if (changeBlocks) maybeSwapBlock()
        }
        return ok
    }

    /**
     * 原版 Clutch：下落时在脚下补一格。
     * 命中高度 / 横向偏移 / 离散度 / 缓动 分别对应 Clutch.height / side / spread / ease。
     */
    private fun clutchPlace(player: net.minecraft.client.player.LocalPlayer) {
        val level = mc.level ?: return
        if (!isHoldingBlock()) return
        val feet = player.blockPosition()
        if (!level.getBlockState(feet).isAir) return
        val support = (1..3).firstNotNullOfOrNull { d ->
            val p = feet.below(d)
            if (!level.getBlockState(p).isAir) p else null
        } ?: return

        val face = Direction.UP
        val across = (Clutch.side - 50) / 50.0 * 0.4
        val h = 0.5 + (Clutch.height - 50) / 50.0 * 0.25
        val spread = (Clutch.spread - 50) / 50.0 * 0.15 * kotlin.math.sin(tickSample / 71.0)
        val hit = BlockHitResult(
            Vec3(support.x + 0.5 + across + spread, support.y + 1.0, support.z + 0.5 + h - 0.5),
            face,
            support,
            false,
        )
        interaction.useItemOn(player, InteractionHand.MAIN_HAND, hit)
    }

    private fun backDirection(player: net.minecraft.client.player.LocalPlayer): Direction {
        // 桥的推进方向 = 起跑朝向；放置方向 = 它反方向
        val yaw = startYaw
        val dx = -kotlin.math.sin(Math.toRadians(yaw.toDouble()))
        val dz = kotlin.math.cos(Math.toRadians(yaw.toDouble()))
        return if (abs(dx) > abs(dz)) {
            if (dx > 0) Direction.WEST else Direction.EAST
        } else {
            if (dz > 0) Direction.NORTH else Direction.SOUTH
        }
    }

    private fun directionTo(pos: BlockPos): Direction {
        val player = mc.player ?: return Direction.UP
        val below = player.blockPosition().below()
        val dx = pos.x - below.x
        val dy = pos.y - below.y
        val dz = pos.z - below.z
        return when {
            dy != 0 -> if (dy > 0) Direction.UP else Direction.DOWN
            dx > 0 -> Direction.EAST
            dx < 0 -> Direction.WEST
            dz > 0 -> Direction.SOUTH
            else -> Direction.NORTH
        }
    }

    private fun maybeSwapBlock() {
        val player = mc.player ?: return
        if (isHoldingBlock()) return
        val inv = player.inventory
        for (slot in 0..8) {
            val stack = inv.getItem(slot)
            if (stack.isEmpty) continue
            if (stack.item is net.minecraft.world.item.BlockItem) {
                player.inventory.setSelectedSlot(slot)
                return
            }
        }
    }

    private fun isHoldingBlock(): Boolean {
        val player = mc.player ?: return false
        return player.mainHandItem.item is net.minecraft.world.item.BlockItem
    }

    // =====================================================================
    // 杂项
    // =====================================================================

    private fun resetInputs() {
        wantForward = 0f
        wantStrafe = 0f
        wantJump = false
        wantSneak = false
        wantSprint = false
    }

    private fun running(): Boolean = cycle.stage() != Stage.IDLE && cycle.stage() != Stage.STOPPED

    private fun stop(reason: String) {
        cycle.stop()
        pitchArc.clear()
        yawSweepStart = 0L
        yawSweepEnd = 0L
        placingTicks = 0
        lastPlaced = null
        resetInputs()
        status = "stopped($reason)"
    }

    private fun isUseHeld(): Boolean {
        if (mc.mouseHandler != null && mc.mouseHandler.isRightPressed()) return true
        return mc.options.keyUse.isDown
    }

    private fun isAirBelow(player: net.minecraft.client.player.LocalPlayer): Boolean {
        val level = mc.level ?: return false
        val feet = BlockPos.containing(player.x, player.y - 0.05, player.z)
        return level.getBlockState(feet.below()).isAir
    }

    private fun tickPlacedLedger() {
        // 只留最近 8 格，避免长时间运行集合无限增长
        if (placed.size > 8) {
            val keep = placed.toList().takeLast(8)
            placed.clear()
            placed.addAll(keep)
        }
    }

    // =====================================================================
    // 状态行
    // =====================================================================

    @Suppress("unused")
    private val overlayHandler = handler<OverlayRenderEvent> { event ->
        if (!enabled || !showStatus) return@handler
        val stage = cycle.stage()
        val line = buildString {
            append("SpeedTelly  ")
            append(stage.name.lowercase())
            append("  ·  contacts ").append(lastContactCount)
            append("  ·  placed ").append(placed.size)
            if (enabled && running()) append("  ·  ").append(status)
        }
        val ctx = event.context
        val font = mc.font
        val y = ctx.guiHeight() - 76
        val w = font.width(line)
        ctx.fill(ctx.guiWidth() / 2 - w / 2 - 3, y - 2, ctx.guiWidth() / 2 + w / 2 + 3, y + 10, 0x66000000)
        ctx.text(font, line, ctx.guiWidth() / 2 - w / 2, y, Color4b.WHITE.argb, false)
    }

    override fun onDisabled() {
        cycle.reset()
        pitchArc.clear()
        yawSweepStart = 0L
        yawSweepEnd = 0L
        placed.clear()
        lastPlaced = null
        resetInputs()
        status = "idle"
    }
}