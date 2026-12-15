# LiquidBounce 26.3 for Android (PojavLauncher / ZalithLauncher)

## 适配说明

基于 LiquidBounce nextgen 0.40.1 (MC 26.3) 适配 Android 平台。

### 自动禁用的功能

| 功能 | 状态 | 原因 |
|------|------|------|
| JCEF / MCEF 浏览器 | ❌ 禁用 | Android 无 Chromium Embedded Framework |
| Discord RPC | ❌ 禁用 | 无 Android 原生库 |
| 深度学习 (DJL) | ❌ 禁用 | PyTorch 原生库无 ARM 版本 |
| 浏览器版 ClickGUI | ❌ 替换 | 使用原生 Kotlin ClickGUI 替代 |
| 浏览器版 HUD | ❌ 禁用 | 浏览器不可用 |
| Theme 前端构建 | ❌ 禁用 | Node.js 项目无法在 Android 编译 |
| 标准功能模块 | ✅ 正常 | 所有作弊模块正常工作 |
| 命令系统 | ✅ 正常 | 可用 `.help` 查看命令 |

### 构建

```bash
# 方法1: 使用标准构建（运行时自动检测 Android）
./gradlew build

# 方法2: 使用 Android 构建配置
cp gradle-android.properties gradle.properties
./gradlew build
```

### 安装

1. 将构建出的 JAR 放入 `.minecraft/mods/` 目录
2. 确保安装了 `fabric-language-kotlin`
3. 启动 Minecraft

### 使用

- **打开 ClickGUI**: 按 `RightShift`（或在 PojavLauncher 中绑定对应虚拟按键）
- **ClickGUI 操作**: 点击模块名切换开关
- **命令**: 在聊天框输入 `.help` 查看可用命令
- **模块绑定**: 使用 `.bind <模块名> <按键>` 命令绑定快捷键

### 已知限制

- ClickGUI 为简化原生版本（无搜索栏、无拖拽排序）
- HUD 浏览器组件不可用
- 自定义主题字体不加载
- 部分依赖 AWT 的字体功能降级为默认值

---

## 本次修复（LegitTelly 安卓可用性）

### 1. 右键无法起步

`Telly.physicalRightMouseDown()` 原来只读 `mc.mouseHandler.isRightPressed()`。安卓启动器的“右键”
多以按键/虚拟按钮注入，不会同步这个状态；而且激活末期脚本会 `setPressed("use", false)`
把 KeyMapping 的按下状态抹掉，导致永远判定不到右键。

现在改为三路取或，并且用**真实输入事件**（`MouseButtonEvent` / `KeyEvent`）单独跟踪：
`useHeldByEvent || mouseHandler.isRightPressed() || keyUse.isDown()`。

### 2. 站在边缘不自动吸附

旧逻辑里 `isLookingAtEdge()` 第一行就要求 yaw 已经在 `45°±2°` 内，而吸附函数又只在
`isLookingAtEdge()` 成立后才调用 —— 鸡生蛋，吸附永远走不到。

现在：
- 新增 `detectEdgeFace()`：只按位置判断“脚离哪条边最近、那条边朝外是否为空”，不看射线、不看朝向。
- 新增 `aimAtFaceGrid()`：站在边缘低头（俯角 ≥ 75°）就自动把视角转向**这条边对应**的斜角网格
  （-Z=46.5°、+X=136.5°、+Z=226.5°、-X=316.5°），6°/tick，约 0.75 秒转完 90°。
- 触发容差放宽到 ±6°（`beginAutomation` 本来就会再对齐一次）。
- 去掉了“射线必须打中侧面中线”的判定：站在方块正上方低头时射线先命中的是**顶面**，
  旧判据在这种站姿下永远不成立。

### 3. 提示文字完全不显示

两个原因叠加：
- `ModuleTelly.kt` 从未派发 `Render2DEvent`，脚本的 `onRender2D` 永远收不到；
- `host/TextRenderer.java` 是空实现（`addText` 什么也不做）。

现在 `OverlayRenderEvent` 会真正派发 2D 事件，`TextRenderer` 改为入队 + 宿主用 `mc.font` 绘制。
屏幕上会有三段式提示：

| 状态 | 文案 | 颜色 |
|------|------|------|
| 未蹲 | `按住 <潜行键> 蹲下` | 红 |
| 蹲了但朝向没对准 | `对准边缘中…` | 黄 |
| 对准了、计时中 | `蹲稳 62%` | 黄 |
| 可触发 | `<潜行键> + <右键>` | 绿 |

屏幕底部还有一行诊断：`√边缘(+X) √俯角 82 ×朝向 +23 蹲√ 右键√ 62%`。

### 4. 其它

- `Print` 默认改为 `true`，聊天栏会提示 `Armed` / `Started` / `Stopped`。
- `Show Activation Hitbox` 仍是空实现（3D 盒子的渲染管线没移植），以屏幕提示为准。


---

# 第二轮改动：模块移植 + Render/HUD 扩展 + 三项 Bug 修复

## 一、三个战斗模块（Add+ 分类）

参考仓库 `https://github.com/c9X61Q/5AP3`（Vape 4.21 的 MC 26.2 Fabric 移植版）。
该仓库**没有名为 `vape26.3` 的目录或分支**（只有 `main` / `fix/bind-capture`），
且三个模块共约 3000 行、全部建立在 Vape 私有运行时（`gg.vape.wrapper.impl.*`、
`RotationManager` / `RotationControlClaim`、`SilentAuraClicker`、`EntityTargetFilterValue`…）之上。

因此这里做的是**机制与参数对齐的等价移植**，落到本 fork 已有的等价子系统：

| 模块 | Vape 机制 | 本实现落点 |
|------|-----------|-----------|
| `AimAssist` | 目标筛选 + 角度平滑（Simple/Adaptive） | `TargetTracker`（FOV/HurtTime/Priority）+ 逐 tick 角度步进 + 抖动 |
| `BlockHit` | Manual/Auto/Lag/Predict 四种模式 | `AttackEntityEvent` 松格挡 → 按模式延迟重新 `useItem` |
| `SilentAura` | 静默旋转 + 点击调度 + 目标筛选 | `RotationManager`(SILENT) + CPS 随机调度 + `TargetTracker` |

参数对照（Vape → 本实现）：

- AimAssist：`distance`→`Range`、`horizontalSpeed`/`verticalSpeed`→同名、`aimVertically`→`Aim Vertically`、
  `requireMouseDown`→`Only While Clicking`、`maxAngle`→`Target` 组内的 `FOV`、`targetMode`→`Priority`
- BlockHit：`mode`→`Mode`、`targetAngle`/`targetDistance`→同名、`requireMouseDown`→`Manual` 模式门控
- SilentAura：`attackRate`→`CPS Min/Max`、`aimSpeed`→`Rotations/AngleSmooth`、`maxAngle`→`FOV`、`targetMode`→`Priority`

> ⚠️ 保真度说明：Vape 的旋转体验（claim 优先级、Adaptive 线程预测）与点击器（RandomClickDelayValue 的分布）
> 无法逐行复刻，本移植保证**行为语义一致**（静默旋转、按 CPS 攻击、格挡打断），不保证逐 bit 相同。

## 二、Render 分类新增 4 个 HUD 模块

| 模块 | 位置 | 主要设置 |
|------|------|---------|
| `Logo` | 左上角，与 Watermark 默认 `(12, 10)` 完全一致 | `Scale`、`Pos X/Y` |
| `Keybinds` | Logo 下方，`Keybinds` 标题 + `功能名 【按键】` 逐行 | `Max Lines`（超出显示 `......`）、`Scale`、`Background Color/Opacity`、`Radius`、`Text Color`、`Pos X/Y` |
| `InfoRender` | 右上角，`PojavBounceNew（天蓝）｜延迟ms｜时:分:秒` | `Text Color`、`Background Color/Opacity`、`Scale`、`Pos X/Y`、`Radius` |
| `ArmorDurability` | 右下角，护甲图标 + 下方耐久数值 | `Scale`、`Pos X/Y`（右/下偏移）、`Show Numbers`、`Text Shadow` |

四个模块全部注册进 `HudEditor.elements`，支持拖拽改位置与拖边框缩放；
`InfoRender` / `ArmorDurability` 是右/下锚定，拖拽时会自动换算回偏移量。

## 三、Bug 修复

1. **LegitTelly 移动端连续放方块掉落/失效**
   `hostPlaceBlock()` 在发 C08 之前补发一个 `ServerboundMovePlayerPacket.Rot`。
   Pojav/Zalith 的触屏视角直接写 `LocalPlayer`，原版 `sendPosition()` 只在“与上一包不同”时发包，
   服务端可能用旧视角做射线校验 → 静默拒绝 → 桥面缺格 → 人踩空。
2. **JumpAutoPlace 参数无效**
   旧实现只“转视角 + 合成一次右键”，而脚本的 `beginAutomation()` 只挂在蹲下激活流程上。
   新增 `Telly.beginAutomationForJump()`：起跳瞬间直接接管自动化（跳过 setup 蓄力阶段），
   `ModuleTelly` 的跳跃分支改为调用它。
3. **NewRender 自定义渲染失效**
   26.3 的 `WorldRenderEnvironment` 使用**相机相对坐标**（参考 `ModuleBlockOutline`），
   旧代码直接把世界坐标丢给 `drawBox`/`drawLinesWithWidth`，几何体被画到摄像机原点之外几千格。
   现已先减去 `event.camera.position()`，手持物品上的描边、裂纹、环绕流星可正常显示。

---

# 第三轮改动（speed-telly 移植 + LegitTelly 完善 + 四项 BUG）

## 一、新增模块 `SpeedTelly`（Add+）

来源：**Speed Telly Mod 1.7.7**，作者 **DanielAtias**，许可 **GPL-3.0-only**。
按 GPL 要求，本工程保留了原作者署名、许可声明与来源说明，见
`src/main/java/.../speedtelly/speedtelly.LICENSE.txt` 与本节。

移植方式：把 `src/core` 下不依赖 Minecraft 的算法类**逐字搬运**（只改 package），
外层驱动按本客户端的模块/事件模型重写：

| 原版 `src/core` | 位置 | 作用 |
| --- | --- | --- |
| `BridgeCycle` | `.../speedtelly/core/BridgeCycle.java` | 跑桥状态机（RUN_UP→TAKEOFF→FLIGHT→PLACING→LANDING） |
| `ClickCadence` | `.../speedtelly/core/ClickCadence.java` | 每 tick 3~4 次点击的节拍分配（RATES 36/38/39 采样） |
| `SpeedPitch` | `.../speedtelly/core/SpeedPitch.java` | 俯仰角曲线（lift/approach/lookTowardGround/settle） |
| `TurnPath` | `.../speedtelly/core/TurnPath.java` | 400 samples/tick 的转头路径 |
| `FlatLine` | `.../speedtelly/core/FlatLine.java` | 纯平地直桥的落点直线 |

**保真度边界（如实说明）**：原版 `SprintBridge.java` 2813 行并挂了
`ClutchFinish` / `SpeedFinish` / `FlatStrokePlanner` / `OpeningLedge` / `LandingPreview`
五个子系统，运行在**渲染帧 400 samples/tick** 的 hook 上。本客户端没有对应的渲染帧钩子，
因此外层驱动改为服务端 tick + 客户端 tick 双驱动，节拍分辨率从 400/tick 降到按 tick 均分，
**速度与落点密度会比原版略低**；设置面板可调，但做不到 1:1 的采样精度。
核心的状态机、节拍、俯仰曲线、转头路径是逐字一致的。

设置项（26 项，全部可在 ClickGUI 调节）：点击键/转向/偏移/换块/漏点队列/末块加转，
以及 Landing、Aim、Timing、Clutch 四个分组。

## 二、LegitTelly 补全与升级

1. **参数全量挂载**：`Telly.java` 里的 `boolSetting/doubleSetting` 之前只存在于脚本内部
   `settings` 列表，ClickGUI 完全看不到。`ModuleTelly.exposeScriptSettings()` 现在把它们
   一一映射成 LB 的 `Value`（双向同步），面板里能调**全部** 20 项。
2. **智能俯仰角吸附**：`Placement Pitch`（默认 74.52°，即源码预设角度）成为
   `pitchCurve()` 的基准，`Auto Pitch Align` 打开后转头时俯仰角自动收敛到该预设值，
   步长读 `Snap Step`。
3. **诊断文本上移**：原来画在 `height - 32`，正好压在血条上；改为
   `height - Info HUD Offset`（默认 58）+ `Info HUD Scale`，可自行微调。
4. **自动站位**：新增 `Auto Position`（默认开）。按 `detectEdgeFace()` 判定的方块面，
   把角色小步挪到"边缘内缩 Position Inset 格"的标准生效点，`Position Tolerance` 内即停，
   `Position Speed` 控制每 tick 位移量；不碰 Y 轴，不改朝向。

## 三、四项 BUG

1. **调色时面板消失**：`SettingRowsRevision.bump()` 会重建整张设置表，`ColorRow` 的
   `open/dragTarget` 是实例字段，重建即归零 → 弹层关闭。现改为按 `Value` 哈希存进
   全局 `STATES`（`PopoverState`），跨重建保留展开与拖拽状态。
2. **改主题色后设置按钮消失**：`ClickGuiPalette` 里 `PANEL_TOGGLE_ICON`、`MODULE_SETTINGS_BORDER`、
   `ACCENT_SUBTLE_BG` 等是 `val` **快照**，类初始化时就把默认色拷走了 → 改主题色后不跟随，
   亮底色 + 白图标 = 视觉消失。现全部改成 `get()` 实时读，并新增
   `contrastIcon()` / `luminance()` 做亮暗自适应，任何主题色下图标与模块名都有对比度。
3. **ArrayList 缩放<1 拖到最右反转**：`applyPreviewDrag` 里 `nx = screenW - x - scaledW`，
   缩放小时 `scaledW` 很小，手指容易拖过界 → `offsetX` 变负 → `resolveX` 走"从右缘回退"
   的另一套语义 → 元素瞬移。现先把落点 `coerceIn(0, screenW - scaledW)`，偏移写回限制在 0..2000。
4. **NewRender 渲染异常**：
   - 移除所有 `drawBox` 填面（白色假方块的来源），只保留 12 条描边；
   - 流星重构为 `drawMeteor`：右手 3D 环形轨迹 + 渐隐拖尾 + `triangleStrip` 光晕球，
     质感对齐 KillAura 的 ghost 特效；
   - 锚点改用摄像机基向量，修正到右手侧 3D 环绕，不再钉在屏幕左侧。

## 四、构建

- Gradle 9.8.0 / Fabric Loom 1.19.7 / JDK 25 / MC 26.3 / Fabric API 0.165.0+26.3 / Kotlin 2.4.20
- `./gradlew jar` → `build/libs/liquidbounce-0.43.0.jar`

---

# 第四轮改动（LegitTelly 站位 / HUD 边框 / NewRender 右手 / ClickGUI 蓝字 / Scoreboard / OpaiDynamicIsland）

## 一、LegitTelly

1. **单块 X / Z 独立偏移**：新增 `Stand Offset X`、`Stand Offset Z`（-0.5 ~ +0.5 格）。
   以前只能靠 `Position Inset` 调"沿吸附面那一轴"，另一轴写死在方块正中，所以只能前后挪；
   现在两条水平轴各一个滑块，落点钳在方块内 0.04 格余量。
2. **位置吸附与转向吸附互斥**：`Stand Locks Rotation`（默认开）。只要角色还在被自动挪位，
   就锁住进入吸附那一刻的 yaw/pitch，转向吸附整段让位；挪进容差后才交还。

## 二、HUD 编辑器边框

- **计分板**：不再写死 150×110。改由 `ModuleScoreboard` 按真实侧栏内容（行数 ×9px、最长行宽）
  算尺寸，编辑器的框与实际画出来的卡片是同一套几何。
- **其余元素**：`previewSize()` 改为按模块自身参数算 —— 通知（`max(200·s, 50+文本宽)` × 行高+30·s）、
  灵动岛（Min Width × Height × Scale）、水印（文本宽 × Font Scale）、目标 HUD（190×80 × UI Scale）。
- **圆角贴合**：`HudElement` 新增 `radius`，预览框圆角取各模块自己的值（通知 5、灵动岛 12、
  目标 8、计分板取模块 Radius），不再一刀切 6。

## 三、NewRender 仍在左侧

`right` 向量符号算反：MC 是右手系（X 东 / Y 上 / Z 南），面朝 +Z 时右手边是 -X，
由 `right = forward × up` 得 `(-cos yaw, 0, -sin yaw)`，原代码写的是它的相反数（= 左手边）。
已改回正确符号，`up` 由 `right × forward` 重算，整套环绕特效现在锁在右手侧。

## 四、ClickGUI 启用态不蓝

上一轮加的 `contrastIcon()` 用「亮度差 > 0.28」判定可读性，深底(0.02)+蓝字(0.22) 只差 0.20，
蓝色被误判成"看不清"换成了白色。改用 WCAG 对比度比值（阈值 2.0）：
蓝/深底 ≈ 3.9:1 保留蓝色，白字压白底 ≈ 1:1 才回退。

## 五、新增 `Scoreboard` 模块（Render）

Mixin 接管 `Hud#displayScoreboardSidebar`（cancel + 自绘），设置：
`Radius`（0~16，语义同 ClickGUI）、`Use ClickGUI Theme`、`Background Color`、`Background Opacity`、
`Use Theme Text`、`Text Color`、`Padding`、`Show Numbers`、`Show Title`、`Text Shadow`。
自绘抛异常时自动回退原版渲染。

## 六、`OpaiDynamicIsland`（Render）替代原 `DynamicIsland`

设置对齐原版：`Theme`(Lavender/Mint/Crimson/Mono)、`Scale`(0.5~2)、`ToggleNotices`，
另加 `Offset X/Y`、`Clock`/`Ping`/`FPS`。
原版依赖 Nextgen 渲染栈（TtfFont / drawCustomElement / ClientRenderPipelines / IslandStatus /
UiLocalization / ModuleScaffold…），本 fork 没有这些符号，故改用 `GuiGraphicsExtractor` +
`drawRoundedRect` 重画：结构（顶部胶囊 → 开关通知行、主题色、缩放）一致，
字体用 MC 自带字体，展开动画以 lerp 近似原版 morph 弹簧。
HUD 编辑器元素已切到新模块（拖拽/缩放/圆角都会写回它的设置）。

## 第五轮（2026-12-15）

### 1. 默认配置对齐
- `InfoRender`：默认开启；Scale 1.1438135、Background Opacity 33、Pos X 700.97644、Pos Y 0、Radius 4。
- `Logo`：默认开启；Scale 0.11018519、Pos X 0、Pos Y 16。
- `ModuleOpaiDymisisland`（Opai 灵动岛）：保持默认关闭。
- `LegitTelly`：全部参数按用户配置写入（Activation 0.1 / Snap 48 / PlacementPitch 76.1982 / Inset 0.5 / Tolerance 0.01 / Speed 0.0697 / StandOffset 0.3018 / SnapStep 8.84 / HUD 79.28+0.892 / ActivationPitch 60 / EdgeLip 1.0 / TriggerTol 8.70 / SnapMaxDelta 180；AutoPosition 默认关）。

### 2. LegitTelly 反作弊化（`telly/Telly.java`）
- `Position Via Keys`（默认开）：AutoPosition 改为把目标方向投影到当前视角的 WASD 基向量，只 `setPressed` 按键，由原版自行量化加速度，不再直接 `setPos`。
- `Legit Movement`（默认开）：`applyMovement` 只写 jump/sneak/sprint，forward/strafe 交还原版按键输入。
- `Use Player Click`（默认关）：放置改为模拟玩家右键（`keyUse` 按下 + 50ms 后释放），走 `startUseItem` 全流程；关闭时仍用 `gameMode.useItemOn`。
- 位置吸附与转向吸附互斥：站位吸附期间锁视角，转向吸附禁用。

### 3. ArrayList 动画
- `Animation` 增加 `alpha`；新增 `Leaving` 列表，模块关闭时 180ms 内行高收缩 + 整体淡出。
- 时间步长归一化的 `smoothing = (1-exp(-speed*dt)).coerceIn(0.18, 0.90)`，避免"巨慢 + 卡顿"。
- 布局改用 `layoutEntries`（在场行 + 离场行），颜色按 alpha 预乘。

### 4. InfoRender 增加 FPS
`PojavBounceNew ｜ 0ms ｜ 60fps ｜ 时:分:秒`

### 5. BlockHit 移植进 KillAura → AutoBlock
- `KillAuraAutoBlock.BlockMode` 新增 `BLOCKHIT("BlockHit")`，与 Basic / Interact / Fake 并列。
- 子设置（对齐 Vape 26.2 `BlockHit`）：`BlockHitMode`（Manual / Auto / Lag / Predict）、`BlockHitReblock`（0~6t）、`BlockHitLagExtra`、`BlockHitOnlySword`、`BlockHitTargetAngle`、`BlockHitTargetDistance`。
- 逻辑：出手前按 `UnblockMode` 松手 → 命中后按子模式回补；Predict 在攻击包发出前先举手（`KillAuraClicker` 内 `isBlockHitPredict` 分支），Lag 在 Reblock 基础上叠加额外延迟，Manual 只在玩家按住右键时回补。
- 保真边界：Vape 的私有运行时（PacketQueue / 自研 Timer）无法搬运，故用本 fork 的 `enforcedBlockingHand` + `interaction.releaseUsingItemInTickLoop()` + `reblockTicks` 时序等价实现。

### 6. ArrayList 离场动画改为"反向播放"（替换掉 180ms 淡出）
- 删除 `Leaving.alpha` 淡出、行高折叠、`fadeStep` 这套慢速淡出逻辑。
- 关闭模块时复用同一个 `Animation`，把 `slide` 从当前值按同样速度收回到 0（即开启动画"从侧边滑入"的逆播放），收到 ≤0.02 才移除该行并回收状态。
- 离场行保留在它原来的槽位（`lastIndex`），不打乱其他行的排布；行高不折叠，等 slide 收完再由剩余行平滑补位。
- 未开启 `Slide In` 时没有"开启动画"可逆，关闭直接移除。

### 7. LegitTelly 合规化（第五轮追加）
- **放置走 FastPlace 同一入口**：新增 `UseCooldownEvent` 处理器，在「玩家式点击窗口」内把右键冷却覆写成 `Place Cooldown`（0~4 tick，默认 0），不再直接改 `Minecraft.rightClickDelay`；点击节奏由 `Click CPS`（1~20）+ ±8% 抖动控制。
- **方块出现有理有据**：玩家式点击前校验 `mc.hitResult` 是否真的命中同一块支撑面且朝向一致（不一致就不点）；点击后 90ms 回验目标格是否已变为非可替换方块，失败就解掉 CPS 节流重试，避免"本地有、服务端没"的鬼影方块。
- **AutoPosition 聪明化**：先潜行蹲稳（等待 `isShiftKeyDown()` 生效，最多 4 tick），再按 WASD 走过去；剩余距离 <0.18 格时改为隔 tick 脉冲微调，防止一步跨过头。
- **ChangeLook 转头**：新增 `ChangeLook Rotation`（默认开）。旋转仍由 `setYRot` 真实驱动，但每个 tick 结束后把上一 tick 的角度写回 `yRotO/xRotO`，交给原版 `getViewYRot(partialTicks)` 逐帧插值，相机连续平滑转而不是每 tick 一跳；进度曲线改 smoothstep。模块启用时用当前视角初始化基准，避免首帧从 0° 甩过来。
