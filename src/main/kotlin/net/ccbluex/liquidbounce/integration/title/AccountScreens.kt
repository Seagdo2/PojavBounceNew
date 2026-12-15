package net.ccbluex.liquidbounce.integration.title

import net.ccbluex.liquidbounce.features.account.AccountManager
import net.ccbluex.liquidbounce.features.account.AccountService
import net.ccbluex.liquidbounce.features.account.MinecraftAccount
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import kotlin.math.roundToInt

// ======== 账号界面配色 (风格与 CustomTitleScreen 一致) ========
private val ACC_BG = ARGB.color(230, 24, 24, 30)
private val ACC_HOVER = ARGB.color(255, 70, 70, 78)
private val ACC_TEXT = -1
private val ACC_SUB = ARGB.color(255, 200, 200, 210)
private val ACC_OVERLAY = ARGB.color(120, 0, 0, 0)
private val ACC_INPUT_BG = ARGB.color(200, 12, 12, 16)
private val ACC_GREEN = ARGB.color(255, 85, 220, 100)
private val ACC_RED = ARGB.color(255, 240, 90, 90)
private val ACC_DELETE = ARGB.color(255, 220, 70, 70)

private const val ACC_BTN_W = 300
private const val ACC_BTN_H = 46
private const val ACC_GAP = 14

/**
 * 【NEW】会话时钟: 记录客户端本次启动后的游玩时间。
 * 首次访问 (打开主菜单) 时初始化, 之后持续累计。
 */
object SessionClock {
    val startMs = System.currentTimeMillis()

    fun playTimeText(): String {
        val totalSec = (System.currentTimeMillis() - startMs) / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}

/** 绘制玩家头像 (皮肤脸部 8x8 区域放大)。[skin] 为空时使用 Steve 默认皮肤。 */
internal fun drawAccountHead(
    ctx: GuiGraphicsExtractor,
    skin: Identifier?,
    x: Int,
    y: Int,
    size: Int,
) {
    val tex = skin ?: Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png")
    // 脸部区域: u=8,v=8, 8x8 (64x64 皮肤)
    ctx.blit(
        RenderPipelines.GUI_TEXTURED,
        tex,
        x, y,
        8f, 8f,
        size, size,
        8, 8,
        64, 64,
    )
}

/** 当前玩家的皮肤纹理 (无玩家时为 null → Steve) */
internal fun currentSkin(): Identifier? = runCatching<Identifier?> {
    val player = Minecraft.getInstance().player ?: return@runCatching null
    player.skin.body().texturePath()
}.getOrNull()

/** 当前是否为微软账号 */
internal fun isMicrosoftSession(): Boolean = runCatching {
    // 26.3 User 无 type 字段: xuid 仅微软账号存在
    Minecraft.getInstance().user.xuid.isPresent
}.getOrDefault(false)

/** 账号管理器主界面: 三个大按钮居中 (离线 / Token / 微软) */
class AccountManagerScreen(private val parent: Screen?) :
    Screen(Component.literal("账号管理器")) {

    private var pendingClick: (() -> Unit)? = null
    private var pressedAt = 0L
    private var pressedIdx = -1
    private var hoveredIdx = -1

    private data class Entry(val title: String, val sub: String, val onClick: (AccountManagerScreen) -> Unit)

    private val entries = listOf(
        Entry("离线账号管理器", "Offline Accounts") { screen ->
            Minecraft.getInstance().gui.setScreen(OfflineAccountsScreen(screen))
        },
        Entry("Token 登录", "Login with Token") { screen ->
            Minecraft.getInstance().gui.setScreen(TokenLoginScreen(screen))
        },
        Entry("微软账号管理器", "Microsoft Account") { screen ->
            Minecraft.getInstance().gui.setScreen(MicrosoftAccountScreen(screen))
        },
    )

    override fun isPauseScreen() = false

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        // 延迟点击 (与主菜单一致的按压反馈节奏)
        tickPending()
        ctx.fill(0, 0, width, height, ACC_OVERLAY)
        val font = font
        val btnW = ACC_BTN_W.coerceAtMost(width - 40)
        val btnH = ACC_BTN_H
        val startY = (height - (entries.size * btnH + (entries.size - 1) * ACC_GAP)) / 2

        hoveredIdx = -1
        for ((i, e) in entries.withIndex()) {
            val y = startY + i * (btnH + ACC_GAP)
            val x = (width - btnW) / 2
            val hovered = mouseX in x..(x + btnW) && mouseY in y..(y + btnH)
            if (hovered) hoveredIdx = i
            val pressed = pressedIdx == i
            ctx.fill(x, y, x + btnW, y + btnH, if (hovered) ACC_HOVER else ACC_BG)
            // 标题 + 副标题
            val titleW = font.width(e.title)
            ctx.text(font, e.title, x + (btnW - titleW) / 2, y + btnH / 2 - 12, ACC_TEXT, false)
            val subW = font.width(e.sub)
            ctx.text(font, e.sub, x + (btnW - subW) / 2, y + btnH / 2 + 2, ACC_SUB, false)
            if (pressed) {
                ctx.fill(x, y, x + btnW, y + btnH, ARGB.color(60, 255, 255, 255))
            }
        }

        // 返回按钮 (左上角)
        ctx.fill(12, 12, 12 + 64, 12 + 22, ACC_BG)
        ctx.text(font, "< 返回", 24, 18, ACC_TEXT, false)
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val mx = click.x.roundToInt(); val my = click.y.roundToInt()
        val btnW = ACC_BTN_W.coerceAtMost(width - 40)
        val startY = (height - (entries.size * ACC_BTN_H + (entries.size - 1) * ACC_GAP)) / 2
        for ((i, e) in entries.withIndex()) {
            val y = startY + i * (ACC_BTN_H + ACC_GAP)
            val x = (width - btnW) / 2
            if (mx in x..(x + btnW) && my in y..(y + ACC_BTN_H)) {
                pressedIdx = i
                pressedAt = System.currentTimeMillis()
                pendingClick = { e.onClick(this) }
                return true
            }
        }
        if (mx in 12..76 && my in 12..34) {
            goBack()
            return true
        }
        return super.mouseClicked(click, doubled)
    }

    private fun tickPending() {
        val act = pendingClick ?: return
        if (System.currentTimeMillis() - pressedAt >= 120) {
            pendingClick = null
            pressedIdx = -1
            act.invoke()
        }
    }

    fun goBack() {
        Minecraft.getInstance().gui.setScreen(parent)
    }
}

/** 离线账号管理器: 列表 (头像+名字+删除) + 添加 + 登录 + 返回 */
class OfflineAccountsScreen(private val parent: Screen?) :
    Screen(Component.literal("离线账号管理器")) {

    private var editing = false
    private lateinit var nameBox: EditBox
    private var message: String? = null
    private var messageUntil = 0L

    override fun isPauseScreen() = false

    override fun init() {
        super.init()
        // 【FIX】选择页不创建文本框; 只有进入「添加离线账户」时才创建 (见 mouseClicked)
        editing = false
    }

    private fun currentName(): String =
        runCatching { Minecraft.getInstance().user.name }.getOrDefault("Player")

    private fun headFor(account: MinecraftAccount?): Identifier? =
        if (account == null) currentSkin() else null

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        ctx.fill(0, 0, width, height, ACC_OVERLAY)
        val font = font

        if (editing) {
            // ===== 添加离线账户 =====
            val title = "添加离线账户"
            ctx.text(font, title, (width - font.width(title)) / 2, height / 2 - 92, ACC_TEXT, false)
            // nameBox 由 widget 管线渲染 (addRenderableWidget)
            // 创建按钮
            val bx = width / 2 - 110; val by = height / 2 - 30
            val bw = 220; val bh = 24
            val hovered = mouseX in bx..(bx + bw) && mouseY in by..(by + bh)
            ctx.fill(bx, by, bx + bw, by + bh, if (hovered) ACC_HOVER else ACC_BG)
            val t = "创建"
            ctx.text(font, t, (width - font.width(t)) / 2, by + 8, ACC_TEXT, false)
        } else {
            // ===== 账号列表 =====
            val accounts = AccountManager.accounts
            val listX = width / 2 - 150
            val listW = 300
            var y = 70

            // 当前登录的离线账号 (置顶显示)
            ctx.text(font, "当前账号:", listX, y, ACC_SUB, false)
            y += 14
            val currentMs = isMicrosoftSession()
            ctx.fill(listX, y, listX + listW, y + 34, ACC_BG)
            drawAccountHead(ctx, currentSkin(), listX + 6, y + 5, 24)
            ctx.text(font, currentName(), listX + 38, y + 7, ACC_TEXT, false)
            val tag = if (currentMs) "微软" else "离线"
            val tagColor = if (currentMs) ACC_GREEN else ACC_RED
            ctx.text(font, tag, listX + 38, y + 20, tagColor, false)
            y += 46

            // 已保存的离线账号
            ctx.text(font, "离线账号列表:", listX, y, ACC_SUB, false)
            y += 14
            if (accounts.isEmpty()) {
                ctx.text(font, "暂无保存的离线账号", listX + 4, y + 4, ACC_SUB, false)
                y += 24
            }
            for (account in accounts) {
                if (y > height - 90) break
                val hovered = mouseX in listX..(listX + listW) && mouseY in y..(y + 30)
                ctx.fill(listX, y, listX + listW, y + 30, if (hovered) ACC_HOVER else ACC_BG)
                drawAccountHead(ctx, headFor(account), listX + 4, y + 3, 24)
                ctx.text(font, account.username, listX + 34, y + 11, ACC_TEXT, false)
                // 删除按钮 (右侧)
                val dx = listX + listW - 28
                val dHover = mouseX in dx..(dx + 22) && mouseY in (y + 4)..(y + 26)
                ctx.fill(dx, y + 4, dx + 22, y + 26, if (dHover) ACC_DELETE else ARGB.color(160, 120, 40, 40))
                ctx.text(font, "X", dx + 8, y + 11, ACC_TEXT, false)
                y += 36
            }

            // 添加按钮
            val ay = height - 70
            ctx.fill(listX, ay, listX + listW, ay + 28, ACC_BG)
            val at = "+ 添加离线账户"
            ctx.text(font, at, (width - font.width(at)) / 2, ay + 10, ACC_TEXT, false)

            // 提示消息
            message?.let {
                if (System.currentTimeMillis() < messageUntil) {
                    ctx.text(font, it, (width - font.width(it)) / 2, height - 40, ACC_SUB, false)
                } else {
                    message = null
                }
            }
        }

        // 返回按钮
        ctx.fill(12, 12, 12 + 64, 12 + 22, ACC_BG)
        ctx.text(font, "< 返回", 24, 18, ACC_TEXT, false)
        super.extractRenderState(ctx, mouseX, mouseY, partialTick)
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val mx = click.x.roundToInt(); val my = click.y.roundToInt()

        if (mx in 12..76 && my in 12..34) {
            goBack(); return true
        }

        if (editing) {
            val bx = width / 2 - 110; val by = height / 2 - 30
            if (mx in bx..(bx + 220) && my in by..(by + 24)) {
                val name = nameBox.value.trim()
                if (name.isEmpty()) {
                    showMessage("请输入账户名!")
                } else {
                    AccountManager.newCrackedAccount(name, online = false)
                    // 创建成功 → 自动返回上一页 (账号列表)
                    editing = false
                    removeWidget(nameBox)
                }
                return true
            }
            return super.mouseClicked(click, doubled)
        }

        val listX = width / 2 - 150
        val listW = 300
        var y = 70 + 14 + 34 + 12 + 14 // 当前账号区之后
        for (account in AccountManager.accounts) {
            if (y > height - 90) break
            // 删除按钮
            val dx = listX + listW - 28
            if (mx in dx..(dx + 22) && my in (y + 4)..(y + 26)) {
                AccountManager.accounts.remove(account)
                runCatching { net.ccbluex.liquidbounce.config.ConfigSystem.store(AccountManager) }
                showMessage("已删除 ${account.username}")
                return true
            }
            // 点击账号 → 登录
            if (mx in listX..(listX + listW) && my in y..(y + 30)) {
                runCatching { AccountManager.loginDirectAccount(account) }
                    .onSuccess { showMessage("已登录 ${account.username}") }
                    .onFailure { showMessage("登录失败: ${it.message}") }
                return true
            }
            y += 36
        }
        val ay = height - 70
        if (mx in listX..(listX + listW) && my in ay..(ay + 28)) {
            editing = true
            nameBox = EditBox(font, width / 2 - 110, height / 2 - 60, 220, 20, Component.literal("玩家名"))
            nameBox.setMaxLength(16)
            nameBox.setHint(Component.literal("输入离线账户名"))
            addRenderableWidget(nameBox)
            setFocused(nameBox)
            return true
        }
        return super.mouseClicked(click, doubled)
    }

    private fun showMessage(text: String) {
        message = text
        messageUntil = System.currentTimeMillis() + 2500
    }

    fun goBack() {
        Minecraft.getInstance().gui.setScreen(parent)
    }
}

/** Token 登录: 输入 token → AccountManager.loginSessionAccount */
class TokenLoginScreen(private val parent: Screen?) :
    Screen(Component.literal("Token 登录")) {

    private lateinit var tokenBox: EditBox
    private var message: String? = null
    private var messageUntil = 0L

    override fun isPauseScreen() = false

    override fun init() {
        super.init()
        tokenBox = EditBox(font, width / 2 - 130, height / 2 - 40, 260, 20, Component.literal("Token"))
        tokenBox.setMaxLength(512)
        tokenBox.setHint(Component.literal("输入 Token (M.xxx 或 Session)"))
        addRenderableWidget(tokenBox)
    }

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        ctx.fill(0, 0, width, height, ACC_OVERLAY)
        val font = font
        val title = "Token 登录"
        ctx.text(font, title, (width - font.width(title)) / 2, height / 2 - 76, ACC_TEXT, false)
        val sub = "Token 登录使用会话令牌直接切换账号 (参照 AccountManager.loginSessionAccount)"
        ctx.text(font, sub, (width - font.width(sub)) / 2, height / 2 - 58, ACC_SUB, false)

        // 登录按钮
        val bx = width / 2 - 130; val by = height / 2 - 8
        val hovered = mouseX in bx..(bx + 260) && mouseY in by..(by + 24)
        ctx.fill(bx, by, bx + 260, by + 24, if (hovered) ACC_HOVER else ACC_BG)
        val t = "登录"
        ctx.text(font, t, (width - font.width(t)) / 2, by + 8, ACC_TEXT, false)

        message?.let {
            if (System.currentTimeMillis() < messageUntil) {
                ctx.text(font, it, (width - font.width(it)) / 2, height / 2 + 30, ACC_SUB, false)
            } else message = null
        }

        ctx.fill(12, 12, 12 + 64, 12 + 22, ACC_BG)
        ctx.text(font, "< 返回", 24, 18, ACC_TEXT, false)
        super.extractRenderState(ctx, mouseX, mouseY, partialTick)
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val mx = click.x.roundToInt(); val my = click.y.roundToInt()
        if (mx in 12..76 && my in 12..34) { goBack(); return true }
        val bx = width / 2 - 130; val by = height / 2 - 8
        if (mx in bx..(bx + 260) && my in by..(by + 24)) {
            val token = tokenBox.value.trim()
            if (token.isEmpty()) {
                showMessage("请输入 Token!")
            } else {
                runCatching { AccountManager.loginSessionAccount(token) }
                    .onSuccess { showMessage("登录成功!") }
                    .onFailure { showMessage("登录失败: ${it.message}") }
            }
            return true
        }
        return super.mouseClicked(click, doubled)
    }

    private fun showMessage(text: String) {
        message = text
        messageUntil = System.currentTimeMillis() + 2500
    }

    fun goBack() {
        Minecraft.getInstance().gui.setScreen(parent)
    }
}

/** 微软账号管理器: 显示当前账号类型 + "暂不支持微软登录!" 提示 + AddServer 风格输入框 */
class MicrosoftAccountScreen(private val parent: Screen?) :
    Screen(Component.literal("微软账号管理器")) {

    private lateinit var inputBox: EditBox

    override fun isPauseScreen() = false

    override fun init() {
        super.init()
        // 输入逻辑照搬 MC 26.3 添加服务器界面的文本输入框 (EditBox + 响应器)
        inputBox = EditBox(font, width / 2 - 130, height / 2 + 4, 260, 20, Component.literal("地址"))
        inputBox.setMaxLength(128)
        inputBox.setHint(Component.literal("暂不支持, 保留输入框"))
        inputBox.setResponder { inputBox.setTextColor(-1) }
        addRenderableWidget(inputBox)
    }

    override fun extractRenderState(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        ctx.fill(0, 0, width, height, ACC_OVERLAY)
        val font = font

        // 屏幕正上方: 暂不支持提示
        val warn = "暂不支持微软登录!"
        ctx.text(font, warn, (width - font.width(warn)) / 2, 24, ACC_RED, true)

        // 当前账号状态卡片
        val cx = width / 2 - 150
        val cy = height / 2 - 90
        val ms = isMicrosoftSession()
        ctx.fill(cx, cy, cx + 300, cy + 56, ACC_BG)
        drawAccountHead(ctx, currentSkin(), cx + 10, cy + 14, 28)
        ctx.text(font, runCatching { Minecraft.getInstance().user.name }.getOrDefault("Player"), cx + 48, cy + 14, ACC_TEXT, false)
        val tag = if (ms) "Microsoft" else "Offline"
        val tagColor = if (ms) ACC_GREEN else ACC_RED
        ctx.text(font, tag, cx + 48, cy + 32, tagColor, false)

        ctx.fill(12, 12, 12 + 64, 12 + 22, ACC_BG)
        ctx.text(font, "< 返回", 24, 18, ACC_TEXT, false)
        super.extractRenderState(ctx, mouseX, mouseY, partialTick)
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val mx = click.x.roundToInt(); val my = click.y.roundToInt()
        if (mx in 12..76 && my in 12..34) { goBack(); return true }
        return super.mouseClicked(click, doubled)
    }

    fun goBack() {
        Minecraft.getInstance().gui.setScreen(parent)
    }
}
