# Quest 运行时记录

## 范围与基线

- 当前主线分支：`main`
- 应用名称：`ViriViri`
- 包名：`com.m0e_n00b.viriviri`
- 上游：Meta Spatial SDK Samples 的 `SpatialVideoSample`
- 上游提交：`d3cc1b7`
- Meta Spatial SDK：`0.13.2`
- 设备：Quest 2，序列号 `1WMHHB63832104`
- 系统：Horizon OS / Android 14，build `UP1A.231005.007.A1`

旧实现 `com.viriviri.app` 保留在 `archive/legacy-android`，只作为技术储备和运行时问题的对照，不再是当前主线。

## 本机构建适配

上游样例使用 `compileSdk = 34`。本机 Android SDK 的 Platform 34 不可用，且自动下载超时，因此当前主线使用：

```text
compileSdk = 36
targetSdk = 34
```

Windows Meta Spatial Editor CLI is installed at:

```text
D:\Program Files\Meta Spatial Editor\v16\Resources\CLI.exe
```

The Gradle Spatial plugin exports `app/scenes/Main.metaspatial` into
`app/src/main/assets/scenes/`. `:app:preBuild` depends on `:app:export`, so a
normal debug build packages the authored MediaRoom environment:

```text
assets/scenes/Composition.glxf
assets/scenes/MediaRoom.gltf
assets/scenes/<exported-textures>.png
```

`SpatialVideoSampleActivity` loads `apk:///scenes/Composition.glxf` and looks
up the exported `MediaRoom` node. The GLXF composition references
`MediaRoom.gltf`; the environment is visible outside system passthrough and is
hidden when MR passthrough is enabled. A Windows export/build validation
confirmed that the debug APK contains `Composition.glxf`, `MediaRoom.gltf`, and
three exported texture PNG assets under `assets/scenes/`. Quest visual
validation of the packaged environment remains a separate manual step.

构建命令：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --no-build-cache --no-daemon
```

## 2D 与沉浸式切换契约

沉浸式通过全局顶栏「2D」进入系统窗口，经 Horizon OS Home 与 PendingIntent 交接。2D 用顶栏「切换到沉浸」返回，并通过共享的 `AppInputConsole` 提供输入。播放控件和浮层见 [UI 结构 §5.9](ui-structure-and-terminology.md#59-2d-窗口)。

`PlayerSession.beginOutputHandoff` 分离当前视频输出，目标宿主把 Surface 接到同一个 `ExoPlayer`。2D 的 TextureView Surface 由应用创建和释放，沉浸式 Surface 由 SDK 持有。返回沉浸式的一次性 Intent 信号允许重新绑定已有 SDK Surface。

| 状态 | 往返约定 |
| --- | --- |
| 播放内容 | 沿用所选媒体身份、分 P、同一个播放会话、当前位置和播放意图。暂停时位置保持，播放时可随播放时钟继续前进。 |
| 播放器参数 | 保留倍速、音量和 Media3 轨道选择。清晰度偏好、显示比例及日常弹幕开关由两端共享。字幕呈现取决于片源与宿主能力，实际码流可按片源能力回退。 |
| 浏览上下文 | 搜索词、筛选条件、结果和搜索／推荐列表已记录的滚动锚点使用共享应用状态。 |
| 空间参数 | 画布大小、舞台缩放和曲率继续由共享状态持有，回沉浸式时再应用到空间舞台。 |
| 宿主局部状态 | 菜单、空降未确认的预览、盯帧显隐和小窗／全屏展示由 2D 界面管理。交接验收核对已提交的播放位置与日常偏好。 |

2026-11-21 的 Windows 构建和单元测试已通过，头显双向切换待验收。设备用例和构建标识见 [HOST-02](device-acceptance.md#host-02原生-2d-与沉浸式播放交接)。

## Bilibili 推荐与播放（早期接入记录）

下列登录、输入法和设备行为对应早期接入阶段。当前 2D 宿主和切换参数见上面的切换契约。

- 默认沉浸式 selector panel 显示 Bilibili 推荐；2D 和沉浸式 UI 共用 application-scoped recommendation state，因此列表、所选条目和浏览/观看目的地在路由后保持一致。沉浸式 Browse session 有明确闭环：`Back to playback` 取消 Browse，任意明确的视频选择（包括当前视频）也只会一次性返回 Playback；普通列表刷新不会关闭 Browse。Compose panel 仅发 AppState command，Spatial Activity 才将其映射为现有 Playback canvas，不创建播放器或 Surface。
- selector panel 使用独立的 `SearchInputPanel`，不再只依赖 Horizon OS 系统 IME。默认 `ChineseT9InputMethod` 在应用内提供多击九宫格拼音、离线热门短语排序和 Android ICU `Han-Latin` 单字候选回退；选中候选后才会写入共享查询。`SearchInputMethod`、`OfflinePinyinLexicon` 和 `SearchInputMethodRegistry` 是纯 Kotlin 扩展边界，其他开发者可注册自己的语言键盘和离线词典，不改 Compose 搜索面板、状态层或 Bilibili provider。输入面板包含 `清空输入` 与 `确定搜索`，只有后者才会请求 WBI 签名的视频搜索；系统虚拟键盘保留为图标触发的备用输入。该面板不创建 Spatial entity、播放器或 Surface。共享状态取消前一搜索并以请求序号丢弃过期结果，`Recommendations` 会重新加载推荐 feed。
- 选择推荐后，独立 `BilibiliPlaybackProvider` 依次解析 `cid`、获取 WBI 图像 key、生成签名 playurl 请求，并仅选择 AVC DASH 视频与 DASH 音频。沉浸式 transport 提供 `Quality` 菜单（Auto、360p、480p、720p、1080p）；切换时在同一 player 上重新解析当前 BV，保留当前位置和 `playWhenReady`。选择的档位是公开 playurl 请求偏好，provider 优先选择不高于目标高度的 AVC，目标不可用时回退到最低兼容 AVC；不登录、不绕过访问限制，也不承诺服务端一定提供该高度。网络、API、解析或兼容流失败显示为可恢复错误，用户仍可返回推荐列表。
- 不发送 Cookie、SESSDATA、access key、用户标识或播放心跳。该公共接口不是稳定 SDK 契约，设备验证时应准备接口变更或限流失败的回退测试。
- 2D 的 TextureView 根据 Media3 VideoSize 更新变换。自动比例按源比例居中，手动比例使用共享设置。

### 旧安装与设备记录

新包已验证可与旧包同时安装：

```text
com.m0e_n00b.viriviri
com.viriviri.app
```

## 已知问题：间歇性长黑屏

### 状态

- 类型：Horizon OS / OpenXR runtime / compositor handoff 风险
- 影响路径：重复 immersive -> 2D -> immersive 切换
- 复现性：间歇性；曾在官方样例第二次切至 2D 时出现，之后连续十余次切换未再次触发
- 当前结论：不是旧 `viriviri` 的播放器、视频接管或业务 Activity 路由独有问题

在官方样例的黑屏现场，系统观察到：

```text
XrLayerInfos (count = 0)
vr_compositor_3664x1920 haveBuffer=true
vr_compositor_protected_3664x1920 haveBuffer=false
vr_compositor_with_depth_test_3664x1920 haveBuffer=false
```

同时，沉浸任务被移入 hidden list，`PancakeActivity` 被系统激活。这与旧实现的 OpenXR compositor 卡帧现场具有相同的关键 SurfaceFlinger 状态。

旧实现中已捕获到更完整的终局日志：

```text
xrBeginFrame timed out waiting for begin frame event
XR_ERROR_RUNTIME_FAILURE
Client has lost focus
OpenXR_SessionImpl: xrEndSession
XrLayerInfos (count = 0)
```

因此当前归因为：Horizon OS 的 immersive / Home / 2D volumetric window 重复交接可能触发 runtime 时序问题。官方样例本轮未在同一时间窗捕获 `xrBeginFrame` timeout，因此不能声称两者的每条日志完全一致；但已足以排除“仅旧应用视频接管导致”的解释。

现场采集命令：

```powershell
adb logcat -c
adb logcat -d -v threadtime > temp\viriviri-spatial-video-handoff.log
adb shell dumpsys SurfaceFlinger > temp\viriviri-spatial-video-surfaceflinger.txt
adb shell dumpsys activity activities > temp\viriviri-spatial-video-activity.txt
```

旧应用的详细证据与 focus 交接问题见：

```text
.trellis/tasks/07-29-stage-b-cross-activity-handoff/research/vr-focus-handoff-input-loss.md
```

## 返回沉浸时的 reference-space 行为

### 用户可见现象

从 2D 窗口返回 immersive 时，用户可能先看到面板保留在离开时的位置，随后面板突然按当前注视方向重新对齐。该表现来自 Horizon OS 返回 immersive 后更新 `LOCAL_FLOOR` / viewer reference space，而非视频播放器或 2D 视频接管。

### 当前策略

不再根据离开与返回时的 `LOCAL_FLOOR` viewer yaw 自动移动 panel。Horizon OS 的
2D 窗口布局与长按重置可能同时改变该 reference space；应用无法可靠区分这类系统
偏移和用户实际转头。此前的自动补偿会把两者叠加，导致偶发性偏航和不稳定布局。

返回 immersive 时保持现有 panel Transform。视频、推荐列表和 `Video Mode` panel
继续作为固定的顶层布局；控制条和 MR 按钮仍是父 panel 子节点。若系统层重置后布局
不适合当前视角，用户可通过现有抓取能力手动放置 panel。

### 验收步骤

1. 启动沉浸式应用并进入 2D 窗口。
2. 在 2D 中转头或长按重置视野后返回 immersive：应用不得额外旋转、移动或缩放 panel。
3. 检查视频、视频列表、`Video Mode` panel 的相对布局保持固定。
4. 检查控制条与 MR 按钮仍跟随其父 panel，且不出现独立漂移。

## 当前边界

- Workbench 外部收起命中层：`WorkbenchOuterDismiss` 必须**引擎可见**且材质**全透明**
  （`alphaMode` = `Blend`、alpha 0）。**不得**设 `Visible(false)` —— 那会让实体退出命中测试，
  该功能会彻底失效。2026-10-06 真机确诊并修复，根因与不变量见
  [research/workbench-dismiss-hit-layer.md](research/workbench-dismiss-hit-layer.md)。
- 舞台上的扳机按压绝不收起 Workbench：舞台无命中几何（其点击是几何判定），因此松手事件会穿过
  幕布打到其后的外层命中板。由 `onStagePrimaryAction()` 每次重新布防
  `suppressOuterDismissUntilMs` 兜住，不要改成只在按压边沿布防。
- 抓本项目 trace 时**按 PID 过滤**，不要用 `-s TAG:I`：本项目 trace 多为 `Log.d`，会被该级别
  滤掉，表现为"什么日志都没有"。用
  `npx -y metavr shell "logcat -d -v time --pid=<pid>"`。
- 无登录播放修复：`/x/web-interface/nav` 会以 `code=-101` 表示匿名状态，但仍在
  `data.wbi_img` 返回播放请求所需的公开 WBI key；provider 必须读取该字段而不是将
  该响应当作登录失败。未增加 Cookie、SESSDATA 或其它凭证。
- 返回沉浸策略：不再做自动 yaw 重定位。`LOCAL_FLOOR` 的返回 pose 受到 Horizon OS
  2D 窗口与系统长按重置共同影响，不能作为可靠的应用层布局校正基准。
- 输出切换修复：同一个 Media3 player 切换 Surface 时不能再显式 `seekTo` 已记录的
  position。DASH seek 会回退到此前关键帧或分段开头；保持播放器自然推进、只替换
  输出 Surface，避免切换后重复播放当前片段。
- 沉浸式 stage 交互：点击可见视频区域只负责进入 Playback canvas 并呼出/reset
  transport controls，绝不直接修改 `playWhenReady`。播放/暂停只能通过 controls 中明确的
  play/pause icon 执行；该规则避免竖屏内容或缩小 hit target 下的意外暂停。
- MR 布局修复：`setMrMode()` 只切换 passthrough 环境与抓取能力，不能重写视频或控制
  panel 的 pose / scale。三块顶层 panel 及控制条使用同一套初始相对布局，避免透视和
  非透视模式间的尺寸、位置和转向基准漂移。
- locomotion 策略：本应用不使用 locomotion，右摇杆专用于舞台调参（上/下缩放，
  左/右曲率）。`VRFeature` 默认以 `LocomotionControls.Right` + enabled 注册
  `LocomotionSystem`，所以 scene ready 处的 `enableLocomotion(false)` 是必需的；
  `setMrMode()` 不再按 `!isMrMode` 重新开启，否则 VR 模式下右摇杆左右会同时被解释为
  转向（Meta 的输入约定即“右摇杆控制视角与转向”）。
- MR reference-space 修复：`setMrMode()` 不得调用 `scene.setViewOrigin()`。该调用会
  在透视模式切换时重置或叠加当前空间基准；view origin 只在 `onSceneReady()` 初始化。
- 2026-08-03：debug APK 已通过 ADB 安装到 Quest 2。ADB 启动请求已路由至
  `SpatialVideoSampleActivity`，但设备当时显示系统 reprojected OS dialog，
  Horizon OS 缓存并阻止启动；因此本次不构成应用启动或交互验收。
- Quest 设备尚未人工验收 2D 接管同一播放会话的实际 Surface 切换。
- 竖屏 aspect probe：沉浸视频 mesh 不再包含应用添加的局部 `-Z` 黑色底板。debug
  构建在每次 distinct `VideoSize` 的 retained `TriangleMesh` 更新后记录
  `ViriViriAspect`，包括 source dimensions、pixel ratio、display aspect 与目标 quad
  half-size。验证 9:16 BV 时应同时记录 `DEV <hash>`、BV ID 和该 logcat event；若
  event 显示 `1080x1920 / 0.5625 / 0.253125x0.45` 而画面仍拉伸，问题在 material
  UV 或 raw Spatial Surface compositor，不能再以第二层黑色 mesh 补偿。不要调用
  `SceneMesh.updateWithTriangleMesh(...)`：引入它的 Quest build 保留 stage hit
  testing 但失去可见视频。2026-08-14 Quest 验证进一步确认 retained
  `TriangleMesh.updateGeometry(...)` 虽保持画面可见，但不能带来有效的可见比例变化。
  所有 `updateWithTriangleMesh` 方案已移除。2026-08-14 Quest 验证确认
  `PanelSceneObject.reshape(PanelConfigOptions)` 可在同一个 video panel、同一 player 和同一
  SDK-owned Surface 上正确应用 `9:16` target 且保持画面可见。该路径现为默认 source-aspect
  修复。Debug-only `Target` / `Plan` / `Apply` controls 保留，以便后续实现类似 Bilibili Web
  的手动强制显示比例；当前不在 release UI 暴露该功能。
- reset orientation diagnostics: debug builds log `ViriViriSpatial` only when
  initializing `LOCAL_FLOOR`/view origin, reaching VR ready, and receiving a
  Spatial session state. The app does not write a panel pose/scale/yaw during
  system long-press reset, `setMrMode`, resume, or session transitions. Capture
  these events before proposing any application-level yaw correction.
- debug 构建包含一个左手 wrist tracking probe：运行时 panel 仅显示
  `DEV <hash>`，使用本地 avatar 的 head/left-hand Transform 更新；追踪 transform
  不可用时隐藏。验收其稳定性、手势/控制器输入隔离、丢失/恢复追踪与不遮挡主画面。
  它没有 Media3 player、Surface 或直播功能。
- 2026-08-13：Quest 验证观察到不定时空间/手部跟随漂移，当前不确定是 Horizon OS
  tracking、`LOCAL_FLOOR` reference space 还是应用 lifecycle。禁止据此增加 yaw
  补偿或重写 panel Transform。后续复现必须记录 `DEV <hash>`、影响范围（全部固定
  panel 或仅 wrist）、操作路径（系统长按重置、菜单、2D/沉浸、Passthrough、手部追踪
  切换）以及 `adb logcat -d -s ViriViriSpatial:I`。
- 2026-08-13：推荐中可能出现“充电专属”内容。匿名普通 UGC provider 在
  `/x/player/wbi/playurl` 未返回 `data.dash` 时会显示 `Bilibili did not provide
  DASH streams`；这表示未获得兼容普通 DASH payload，不等于 decoder 或 Spatial
  video 故障。先记录 BV ID、API result code/message、`data.dash` 是否存在和可见
  access marker；禁止记录 signed media URL、Cookie、SESSDATA、CSRF 或完整响应。
- 2D/immersive handoff 黑屏尚无应用层根治方案。
- 若系统结束 OpenXR session，应用不能强制重启 Horizon OS PhaseSync、恢复 runtime focus 或清理 stale compositor frame。
- reference-space 重定位策略仅保持面板相对于返回时用户姿态的连续性；它不是跨 session 的持久世界锚定方案。

## 相关文档

- [quest-device-debug-loop.md](quest-device-debug-loop.md) — 设备调试闭环：构建变体、装机校验、截图（含单眼 crop）、日志流程、A/B 纪律、陷阱清单
- [ui-structure-and-terminology.md](ui-structure-and-terminology.md) — 面板/槽位/实体的当前实现
- [spatial-coordinates.md](spatial-coordinates.md) — 坐标系约定
