# UI 结构与术语参考（当前实现）

## 文档定位

本文以**当前源码为准**，描述 viriviri 的 UI 结构层级与对应术语，用于回答三个问题：

1. 界面上看到的一块区域，在代码里叫什么？
2. 它挂在哪个宿主、哪个 Spatial 实体、哪个槽位（slot）下？
3. 它是**已接线到 runtime**，还是只存在于 `spatial-workbench-core` / `playback-stage-core` 的**契约层**？

平台内容入口专项核对：2026-11-13。仅同步编译期适配器、启动配置、身份／能力与弹幕运行路径；不更改既有空间／输入台事实。Windows JVM／APK 证据见[专项验收记录](../.trellis/tasks/11-10-platform-provider-slice/verification.md)，不将测试源码存在或构建通过当作实机通过。

2026-11-26 更新幕布落点、等比缩放与亮度范围。用户已验收前一构建的曲面弹幕、天空与植物调光和头盔刻线样式。本轮修正仍待头显复测。历史证据见[正式舞台验收边界](production-stage-rendering.md#验证边界)。

与本文的关系：

| 文档 | 内容 |
| --- | --- |
| 本文 | 当前实现的结构与命名事实 |
| [视频平台接入](video-platforms.md) | 编译期适配器、受限打包配置、能力降级与离线 Fake 验证边界 |
| [immersive-ui-low-code-architecture.md](immersive-ui-low-code-architecture.md) | 目标架构与主题系统设计（含大量未实现项） |
| [prototypes/workbench/README.md](prototypes/workbench/README.md) | Web 原型的交互契约与信息层级 |
| [spatial-coordinates.md](spatial-coordinates.md) | 坐标系与正负方向 |
| [统一组件目录](components/README.md) | 模块、注册组件与源码索引；组件参数、所有权、生命周期及实现状态 |
| [research/workbench-dismiss-hit-layer.md](research/workbench-dismiss-hit-layer.md) | 外部收起命中层的根因、修复与不变量 |
| [immersive-theme-runtime-design.md](immersive-theme-runtime-design.md) | 主题运行时的现状核实、目标设计与三类 group 分离（**含本文标注的两处修正依据**） |

标注约定：

- **[实现]** —— 已在 runtime 生效。
- **[契约]** —— 存在于纯 Kotlin core 模块的类型/协调逻辑，尚未被 runtime 使用；条目明确所属模块。
- **[未接线]** —— runtime 已声明该名称，但没有对应实体或行为。

---

## 1. 宿主层

产品入口由四个 Activity 宿主与一个 SDK 场景组成，同一个 `ExoPlayer` 贯穿产品输出。
原理验证只保存在 codex/geometry-overlay-poc 分支；当前包仅保留正式入口。

```text
ViriViriApplication
├── BuiltInPlatforms.load                # 打包 JSON -> 配置校验 / 惰性工厂选择
│   └── PlatformAppServices              # VideoPlatform + 可选 B站 legacy 服务
└── appState: ViriViriAppState            # 全局产品状态（唯一）
    ├── contentSession: PlatformContentSession # 内容能力、平台身份与请求代次
    ├── PlatformMediaSourceFactory       # 纯 PlaybackSource -> Media3 source；不建播放器
    └── playerSession: PlayerSession      # 唯一 ExoPlayer + 唯一活动 Surface

宿主（Host）
├── SpatialVideoSampleActivity : AppSystemActivity     # 沉浸式模式宿主（ECS / 面板注册 / 实体树）
│   ├── registerPanels()   -> 声明全部 Spatial panel
│   ├── onSceneReady()     -> 注册 component / system，构建 skydome
│   └── onVRReady()        -> 构建 workbench 实体树与面板父子关系
│
├── PancakeActivity : ComponentActivity                # Horizon OS 2D 窗口
│   └── PancakeScreen()    -> 共享 Compose UI + TextureView 视频输出
│
├── MRPanel : ComponentActivity                        # mr_panel 的内容宿主（Intent panel）
│   └── GlobalNavigation() -> 顶部全局导航 Compose 内容
│
└── MoviePanel : ComponentActivity                     # video_selector_panel 的内容宿主（Activity panel）
    └── ImmersiveLeftPanel() -> 左侧 Detail rail Compose 内容
```

术语对应：

| 术语 | 类型 / 文件 | 说明 |
| --- | --- | --- |
| 沉浸式模式宿主 | `SpatialVideoSampleActivity` | 唯一拥有 ECS 实体树与面板注册的 Activity |
| 2D 窗口宿主 | `PancakeActivity` | Horizon OS `PancakeActivity` 路由；`PancakeScreen` 是它的根 Composable |
| 面板内容宿主 | `MRPanel` / `MoviePanel` | 只承载 Compose 内容，不拥有实体、播放器或 Surface |
| 播放器会话 | `PlayerSession` | 唯一 `ExoPlayer` + `attach2dSurface` / `attachImmersiveSurface` 输出切换 |
| 应用状态 | `ViriViriAppState` | 推荐、选中视频、目的地、搜索工作区、播放参数 |

> 约束：以上任何一层都不得创建第二个播放器、第二个视频 `Surface` 或第二个 MediaStage。
> 详见 `.trellis/spec/frontend/media3-surface-handoff.md`。

[实现] `AppPlaybackLifecycle` 以当前播放 Activity 为所有者，区分暂时退到后台、2D／沉浸交接和正式退出。后台暂停播放器，正式退出时保存观看进度并释放 `PlayerSession`，然后结束进程。沉浸正式退出接收 XR `EXITING`、`onSpatialShutdown` 及 Activity 结束回调；「设置 → 退出应用」进入同一流程。交接期间源宿主的关闭事件不会中断目标宿主，目标超时则结束保护。

---

### 1.1 内容平台不拥有空间或播放器

[实现，app] [Application](../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt) 经 [BuiltInPlatforms](../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt) 使用与离线测试相同的严格配置／注册入口。默认打包选择 B 站，进程内不热切换；缺失／损坏配置、未知 schema／平台或工厂身份不符进入明确不可用状态，不回退 B 站。Fake 只有开发构建显式选择才可用；不是远程插件或主题 YAML renderer。

`PlatformContentSession` 将推荐、搜索、热词、详情、相关、播放和弹幕转发到所选 `VideoPlatform`；`PlatformCapabilities` 同时限制 UI 入口和执行命令。列表用 `VideoPageRequest`／`VideoPage.nextCursor`，游标由平台解释，短页不能独自决定结束。内容身份为 `MediaIdentity(platformId, videoId, partId)`，作者为 `CreatorIdentity(platformId, creatorId)`；`stableKey` 带平台命名空间，不将 BV／数字 CID 当作通用约束。

`ContentPlaybackRequest` 绑定完整身份与播放代次；`PlaybackSource` 只是 progressive 或视频／音频合并描述，统一媒体工厂为原 `PlayerSession` 构建 source。公开作者浏览是独立可选能力；账号／评论／关注仍是 B 站 legacy，不支持时不创建其控制器或读取会话。平台切片不新增面板、实体、Surface 或播放器，也不改变以下空间及输入所有权。

## 2. Spatial 实体树（沉浸式模式）

### 2.1 实体父子关系

舞台实体在 `onVRReady()` 中按「先锚点、后子节点」的顺序创建，舞台面板挂在
`spatialized_video_panel` 之下。输入台由场景预置，运行时独立定位，不继承舞台姿态。

```mermaid
graph TD
    Scene["Scene 根<br/>(Meta Spatial Editor 导出的 GLXF)"]
    Scene --> MediaRoom["MediaRoom<br/>环境 GLXF"]
    Scene --> Cockpit["CockpitHull<br/>静态驾驶舱 · NoCollision"]
    Scene --> Sky["skydome<br/>SDK skybox · 按场景绑定全景贴图 · NoCollision"]
    Scene --> CockpitResetCover["CockpitResetCover<br/>复位翻盖 · NoCollision"]
    Scene --> CockpitHeader["CockpitHeaderAnchor"] --> CockpitNav["mr_panel（驾驶舱）"]
    Scene --> CockpitBrowse["CockpitBrowseAnchor"] --> CockpitCenter["center_content_panel（驾驶舱）"]
    Scene --> CockpitDock["CockpitDockAnchor"] --> Dock["cockpit_dock"]
    Dock -.-> CockpitWorkbench["CockpitWorkbenchState · 工作台组合与独立面板"]
    Stage -.-> CockpitWorkbench
    Scene --> CockpitTransportAnchor["CockpitTransportAnchor"] --> CockpitTransport["controls_id（驾驶舱）"]
    Scene --> CockpitDetails["CockpitDetailsAnchor"] --> Detail["cockpit_details"]
    Scene --> CockpitRight["CockpitRightAnchor"] --> Right["cockpit_right"]
    Right --> CockpitViewer["image_viewer_panel（驾驶舱）"]
    Scene --> CockpitLeftDanmaku["CockpitLeftDanmakuAnchor"] --> LeftDanmaku["cockpit_left_danmaku"]
    Scene --> CockpitRightDanmaku["CockpitRightDanmakuAnchor"] --> RightDanmaku["cockpit_right_danmaku"]
    Scene --> CockpitControl["CockpitControlAnchor"] --> Console["cockpit_console_controls"]
    ViewPose["头部视野"] --> Visor["cockpit_helmet_hud"]
    Scene --> CenterAuthored["WorkbenchCenterContent<br/>scene 节点 → panel @id/center_content_panel"]
    Scene --> OuterDismiss["WorkbenchOuterDismiss<br/>运行时 Visible(false) + 不可命中（惰性节点，见 2.3）"]

    Root["workbenchRootEntity<br/>非 Panel 抓取锚点<br/>IsdkBoxCollider + IsdkGrabbable"]
    Root --> GrabBar["grab_bar_panel<br/>可见抓手条（不可抓取/不可命中）"]
    Root --> Stage["spatialized_video_panel<br/>MEDIA_STAGE · 屏幕与交互面板父节点"]

    Stage --> Surface["videoSurfaceEntity<br/>SDK PanelShape · 开孔网格与合成层"]
    Surface -.-> MediaOutput["PanelSurface<br/>几何变化时保留的解码输出"]
    Surface -.-> PointerFeedback["IsdkDefaultCursorSystem<br/>原生命中 · 短线与落点"]
    Stage --> LeftRail["video_selector_panel<br/>左 Detail rail · yaw -45°"]
    LeftRail --> ImageViewer["CommentImageViewer / image_viewer_panel<br/>原图查看 · 前方 8 cm · 独立 UI"]
    Stage --> RightRail["mode_panel<br/>右 Context rail · yaw +45°"]
    Stage --> Transport["controls_id<br/>TRANSPORT · pitch 20°"]
    Stage --> PlaybackTools["immersive_playback_tools<br/>进度预览／空降／盯帧（86%）"]
    Transport -.->|播放选项／字幕| PlaybackTools
    PlaybackTools -.->|空降／盯帧占用期间隐藏并解除命中| Transport
    PlaybackTools -.->|盯帧含暂隐：排除其他面板的绘制和命中| FrameIsolation["双场景显隐规则（非实体）<br/>导航、工作台、Dock、侧栏、HUD、控制台、输入台、腕板和抓取条"]
    Stage --> Nav["mr_panel<br/>SYSTEM_TOOLBAR · pitch -40°（向下朝用户）"]
    Stage --> Center["center_content_panel<br/>中心工作区"]
    Stage --> Backdrop["stage_backdrop_panel<br/>压暗层 · NoCollision"]
    Stage --> Danmaku["danmaku_overlay_panel<br/>全舞台透明网格 · 弹幕、字幕与全局消息 · NoCollision"]
    Scene --> InputRoot["InputMethodAnchor<br/>独立输入台 · ImmersiveInputPanelHost<br/>外层行为 InputPanelDeformer"]
    InputRoot --> Ime["InputMethodKeyboard / input_method_panel<br/>输入台 · 呼出/拖拽时更新倾角与尺寸"]
    InputRoot --> InputGrab["InputMethodGrabBar / input_method_grab_bar_panel<br/>双圆形按钮 · 拖动/复位"]

    LocalLeftHand["本地左手／左手柄姿态"] -.->|WristAttachedSystem 换算为左表位| WristPanel["wrist_quick_controls_panel<br/>WristQuickControls · 独立 UI"]
```

[实现] 驾驶舱的固定点由 Spatial Editor 导出，只有切入驾驶舱时才重挂已有导航与中心面板。
幕布和抓手仍走原舞台变换。驾驶舱默认幕布深度为 1.94 米。Header 位于深度 1.48 米、高度 2.36 米，与默认观影室顶栏同深。
Dock 的可见中心位于深度 1.34 米、高度 0.79 米，曲面半径 4.8 米。播放控制在其上方，中心深度 1.27 米、高度 1.12 米。
中心工作区深度 1.72 米，两侧工作区中心深度各 1.29 米，面板宽 0.76 米。
舱体和侧台随座位标定一起后移 0.12 米并抬高 0.06 米，用户的跟踪原点保持稳定。
驾驶舱尺寸预设与摇杆连续调节都进入既有舞台几何提交。改变尺寸时抓手根据新半高移动，幕布中心保持原位。拖拽范围以最大尺寸时的幕布外边界为基准。当前幕布越小，允许的中心 X/Y 范围越宽，使左、右、上、下边缘仍能到达同一边界。曲面 X 按幕布在水平方向的投影半宽计算，Y 范围换算到抓取条锚点。
切回观影室恢复其舞台姿态和调节参数。透视切换沿用当前场景的舞台姿态和调节参数。
头盔刻线由 `CockpitHelmetHudSystem` 逐帧使用跟踪姿态放置，带轻微辉光，与头盔弹幕共用半径 7 米的曲面。驾驶舱顶栏「更多」可单独关闭刻线，
该设置由 `AppAppearance` 保存，头盔弹幕继续读取独立的模式状态。
两个场景共用 SDK skybox，观影室与驾驶舱绑定各自的 Android 全景贴图。驾驶舱使用 4096 × 2048 的原创全天球星空。星点按球面方向合成，云带采样三维噪声，保持极区和经度接缝连续。素材生成流程见 [Quest 运行记录](quest-runtime-notes.md)。
透视开启时隐藏 skybox 和实体环境。场景亮度更新环境光、方向光、IBL，以及 `ImmersiveSky` 的独立亮度参数。天空材质采样当前绑定的全景贴图后才乘亮度，调光不替换贴图。观影室植物的贴图使用受光照的基色通道。

### 2.2 深度与姿态（stage-local 坐标，单位：米）

[实现] 正式入口只有一套显示路径。`PlaybackStageController` 消费已有状态与视频尺寸，
持有完整 `PlaybackStageLayout`；`PlaybackStageGeometrySystem` 仅请求主线程帧。
`requestProductionStageFrame` 合并 33 ms 内的更新，取最新完整参数；所有面板就绪后，
`PlaybackStagePanelRenderer` 在主线程提交几何。失败保留请求且不提供已应用输入目标。

```text
app state / video size -> PlaybackStageController -> complete latest layout
PlaybackStageGeometrySystem -> main Handler (33 ms coalescing)
                            -> PlaybackStagePanelRenderer
                               ├─ createVideoPresentation: SDK 开孔与合成层使用同一最终形状
                               ├─ RetainedStageVideoOutput: 几何变化保留原解码 Surface
                               ├─ backdrop reshape: same View / Display / Surface
                               ├─ updateStageDanmakuMesh: 原位更新全 viewport 文字网格
                               ├─ 文字直接采样 Compose 纹理，不依赖开孔、不写深度
                               └─ ECS local Transform -> existing TransformParent chain
```

视频使用 `videoContent`，弹幕和压暗层使用完整 `viewport`，保留完整帧采样。
尺寸、曲率、比例变化使用最终几何重建一组 SDK 开孔和视频合成层。视频实体及其解码 `PanelSurface` 保留，
几何更新不调用播放器绑定。先前的视频 reshape 候选因缩放不同步及曲面消失撤回。

压暗面板只 reshape；弹幕和字幕原位上传顶点。不重挂 Compose 或 resize Display；像素预算固定 1280×720 dp @160。
驾驶舱与观影室的舞台弹幕和字幕使用同一透明颜色网格，采用完整 viewport 与幕布曲率，无玻璃或单独的文字合成层。
更新时检查 Surface/Display 身份，首个完整提交成功后显示文字。滚动弹幕的布局覆盖竖屏画面两侧，CC 字幕仍按视频宽高排版。
压暗层、菜单和视频保持各自的可见性策略。透明绘制按 §5.7 明确排序，不通过改变空间位置调整优先级。

布局计算最终尺寸、有效半径和层间距。SDK 轴原点载体的曲面 local Z 为 scaled base 减有效半径；
平面和表面中心原点的文字网格直接使用 scaled base。舞台的 ECS 世界倍率保持 1。
初始与当前应用布局由单一控制器拥有，舞台输入使用 `appliedLayout`，不是尚在排队的参数。
坐标含义见[spatial-coordinates.md](spatial-coordinates.md)，迁移与验收边界见
[production-stage-rendering.md](production-stage-rendering.md)。
目标结构另见[immersive-ui-low-code-architecture.md](immersive-ui-low-code-architecture.md)
与[工作台原型](prototypes/workbench/README.md)。

| 实体 | 术语 | 本地位置（x, y, z） | 旋转 | 父节点 |
| --- | --- | --- | --- | --- |
| `workbenchRootEntity` | 工作台锚点 `workbenchRoot` | 世界坐标，抓取条所在高度 | — | Scene |
| `grab_bar_panel` | 抓手条 `grab_bar` | (0, 0, 0) | — | `workbenchRoot` |
| `spatialized_video_panel` | 媒体舞台 `MediaStage` | (0, `currentStageAnchorOffsetY()`, 0) | — | `workbenchRoot` |
| `videoSurfaceEntity` | [实现] SDK 视频合成层与默认开孔的共用载体 | (0, 0, `entityLocalZForSurface(videoSurfaceBaseLocalZ)`) | — | MediaStage |
| `video_selector_panel` | 左侧 Detail rail | (-`railX`, 0, `railLocalZ`) ≈ (-1.05, 0, -1.05) | yaw `-45°` | MediaStage |
| `image_viewer_panel` | [实现] 独立图片查看器 `CommentImageViewer` | (0, 0, -0.08)，由 MSE 授权 | 继承左轨 | `video_selector_panel` |
| `mode_panel` | 右侧 Context rail | (+`railX`, 0, `railLocalZ`) ≈ (+1.05, 0, -1.05) | yaw `+45°` | MediaStage |
| `controls_id` | 播放控制 `Transport` | (0, -0.78, -0.66) | pitch `20°` | MediaStage |
| `immersive_playback_tools` | [实现] 播放工具／选项 | 选项底边高出控制条 6 cm、朝幕布退 10 cm；预览、空降、盯帧沿用舞台偏移 | 与舞台同向 | 选项／字幕挂 `controls_id`，其余挂 `spatialized_video_panel` |
| `mr_panel` | 全局导航 / 系统工具条（`PanelSlot.SYSTEM_TOOLBAR`） | (0, 0.90, -0.58) | pitch `-40°`（向下朝用户；原 `+8°` 是后仰，2026-10-20 修正） | MediaStage |
| `center_content_panel` | 中心工作区（scene 节点 `WorkbenchCenterContent`） | (0, `centerLocalY` = -0.03, -0.52) | 无 | MediaStage |
| `stage_backdrop_panel` | 舞台压暗层 `StageBackdrop` | (0, 0, `entityLocalZForSurface(+0.01)`) | 无 | MediaStage |
| `danmaku_overlay_panel` | 弹幕与字幕覆盖层 | (0, 0, 缩放后的 `stageDanmakuBaseLocalZ`) | 无 | MediaStage |
| `InputMethodAnchor` | [实现] 独立输入台根 | 默认当前水平前方 0.42m，头部下方 0.25m | 呼出/拖拽时 yaw 面向用户，pitch 按水平距离计算；松手冻结 | 世界空间 |
| `input_method_panel` | [实现] 输入台（`CinemaInputConsole` 内容） | (0, 0, 0) | 继承根节点 | `InputMethodAnchor` |
| `input_method_grab_bar_panel` | [实现] 拖动／恢复默认条 | (0, -0.125 × 距离倍率, 0) | 继承根节点 | `InputMethodAnchor` |
| `wrist_quick_controls_panel` | [实现] 手腕快捷面板 | `WristWatchPlacement` 按输入类型估算左手背表位 | 与头显同方向 | 世界空间；`WristAttachedSystem` 写入，无 ECS 父节点 |

派生几何：

```text
railX        = centerWidth/2 + railGap + railWidth/2 · cos(railYaw)
railArcRadius= railX / sin(railYaw)
railLocalZ   = -railArcRadius · cos(railYaw)      # 相对 MediaStage 的舞台本地 Z
centerLocalY = centerBottomLocalY + centerHeight/2
```

固定尺寸常量：

```text
centerWidth = 1.50 m     centerHeight = 1.20 m
railWidth   = 0.70 m     leftRailHeight = 0.90 m   rightRailHeight = 0.58 m
railYawDegrees = 45°     stageBackdropAlpha = 0.42
STAGE_WORLD_Z = 2.00 m   STAGE_DEFAULT_WORLD_Y = 2.14 m
```

[实现] 两场景的 `videoSurfaceEntity` 启用 `MeshCollision.LineTest`。视频载体共用幕布提交的宽高、有效半径和轴位置，SDK 绘制短线和落点。历史差异与复测步骤见[射线命中排查](immersive-ray-hit-troubleshooting.md)。
原生视频点击按钮为零，舞台主操作只由 `AnalogMediaStageTuningSystem` 的扳机按下沿处理。

### 2.3 场景（Meta Spatial Editor）授权部分

固定环境与命中层由 scene 负责，不在 Kotlin 中新增固定实体，节点名为稳定契约：

```text
app/scenes/Composition/Main.scene
├── MediaRoom              -> projref:MediaRoom/Main.metaspatialobj     环境模型
├── WorkbenchCenterContent -> panel '@id/center_content_panel'          中心面板占位
├── CommentImageViewer     -> panel '@id/image_viewer_panel'           独立图片查看器（默认隐藏）
├── WorkbenchOuterDismiss  -> projref:WorkbenchOuterDismiss/...         惰性节点（运行时不可命中 + 隐藏）
├── InputMethodAnchor     -> 独立输入台根（运行时定位）
├── InputMethodKeyboard   -> 输入面板（运行时绑定到 InputMethodAnchor）
└── InputMethodGrabBar    -> 拖动／复位条（运行时绑定到 InputMethodAnchor）
```

> **2026-10-07 反转（任务 `10-07-stage-tap-cannot-close-workbench`，R3）**
>
> `WorkbenchOuterDismiss` **不再是命中层**。它现在被 `hideOuterDismissHitLayer()` 设为
> **不可命中 + `Visible(false)`**，是一个**惰性节点**。"点工作台之外/空旷处收起"改由
> 舞台扳机的 **void 结果**接管（射线**什么都没打中**时关闭）。

历史原因仍然有效，值得保留：k82 当年必须把它做成「引擎可见 + 材质全透明」，因为当时它是**唯一**的
"点外部收起"目标，而 `Visible(false)` 会让实体退出命中测试（2026-10-06 真机确诊）。**现在要的恰恰相反**：
一块位于空旷处的可命中板会让 SDK 在"本该什么都没有"的地方画出**目标点指示器**——这正是用户
2026-10-07 报告的直觉冲突。

因此现在三者同时成立：
- 运行时**不加** `Hittable` 组件。导出制品 `Composition.glxf` 中该节点**不含任何组件**，
  所以它的可命中性**只**来自 Kotlin，场景侧无需改动；
- 运行时设 **`Visible(false)`** —— 这既移出命中测试，又**关掉 k82 遗留的未决风险**
  （alpha-0 的 `Blend` 材质可能写深度、遮挡工作台后方的环境几何）；
- 材质**保持原样**（k82 的 `Blend` 改动变得不必要但无害）。

**`app/scenes` 零改动**：`app/scenes/Composition/Main.scene` 的 `Visibility` `visible: true` 与
`WorkbenchOuterDismiss/materials/Material.metaspatialmaterial` 都未改。

> ⚠️ **未决的耦合**：void 路径需要该区域射线打到 **nothing**。若 `MediaRoom` 或后方其它几何
> **可命中**，射线会落在它上面 → 不再触发 void → 等于**失去**"点外部收起"。此点**无法静态判定**，
> 由 `ViriViriStageTap` 诊断行给出答案（`adb logcat -s ViriViriStageTap:I`）。

`WorkbenchCenterContent` 在运行时被 `bindCenterContentPanel()` 重新挂到 MediaStage 并改写
`PanelDimensions`，因此 scene 里授权的尺寸不是最终尺寸。

[契约] `CinemaTheme.create()` 声明的 `media_stage_anchor`、`transport_anchor` 等是主题契约命名。
驾驶舱固定位置使用实体树中记录的实际导出锚点，现有 Kotlin 运行时还创建动态面板和 SDK 视频实体。
场景预置的面板节点为 `WorkbenchCenterContent`、`CommentImageViewer`、`InputMethodKeyboard` 和 `InputMethodGrabBar`。
它们的注册、重挂与显隐在对应宿主中处理。

---

## 3. 面板注册与内容映射

视频 `SceneObject`（由 SDK `PanelShape` 创建开孔与合成层）由 Activity 直接登记到 `SceneObjectSystem`，不新增视频 `PanelSlot` 或独立开孔。

### 3.1 注册表（`registerPanels()`）

| 资源 id | 面板术语 | 注册方式 | 内容实现 | 形制（m） | 显示（dp / dpi） |
| --- | --- | --- | --- | --- | --- |
| `controls_id` | Transport | `LayoutXMLPanelRegistration`(`layout/controls.xml`) | Android View 层 | 1.32 × 0.276 | 460 × 96 @600 |
| `immersive_playback_tools` | [实现] 播放工具／选项 | `ViewPanelRegistration` | `ImmersivePlaybackToolsView` 内的 `ImmersivePlaybackTools` / `ImmersiveTransportOptions` | 1.54 × 0.83 | 600 × 324 @600 |
| `video_selector_panel` | Left Detail rail | `ActivityPanelRegistration`(`MoviePanel`) | `ImmersiveLeftPanel` | 0.70 × 0.90 | 361 × 464 @800 |
| `mode_panel` | Right Context rail | `ComposeViewPanelRegistration` | `ImmersiveRightPanel` | 0.70 × 0.90 | 361 × 464 @800 |
| `mr_panel` | System toolbar / Global nav | `IntentPanelRegistration`(`MRPanel`) | `GlobalNavigation` | 1.24 × 0.30 | 520 × 128 @600 |
| `center_content_panel` | Center workspace | `ComposeViewPanelRegistration` | `ImmersiveCenterContentPanel` | `centerWidth` × `centerHeight` | 768 × 615 @512 |
| `image_viewer_panel` | [实现] Image viewer | `ComposeViewPanelRegistration` | `ImageViewerPanel` | 0.95 × 1.10 | 486 × 563 @512 |
| `input_method_panel` | [实现] Input console | `ComposeViewPanelRegistration` | `ImmersiveInputMethodPanel` | 基础 0.44 × 0.18469，最远整体放大至宽 0.68 | 832 × 348 @512 |
| `input_method_grab_bar_panel` | [实现] Input grab/reset | `ComposeViewPanelRegistration` | `ImmersiveInputGrabBar` | 基础 0.10 × 0.036，双圆形按钮随输入台同比例放大 | 178 × 64 @160 |
| `stage_backdrop_panel` | Stage backdrop | `ComposeViewPanelRegistration` | `StageBackdrop` | `PlaybackStageGeometry.viewport`，完整舞台宽高 × 共享 scale | 固定 1280×720 dp @160，与物理 16:9 匹配 |
| `danmaku_overlay_panel` | 弹幕与字幕覆盖层 | `ComposeViewPanelRegistration` | `DanmakuOverlay` / `playbackCaptionText` / `AppMessageOverlay` | `PlaybackStageGeometry.viewport`，完整 viewport，不跟视频比例变化 | 固定 1280×720 dp @160，透明颜色网格，保留 UI 资源 |
| `grab_bar_panel` | Grab bar | `LayoutXMLPanelRegistration`(`layout/grab_bar.xml`) | 图标 + 文案 | `GRAB_BAR_WIDTH_METERS` × `GRAB_BAR_HEIGHT_METERS` | 512 × 56 @600 |
| `wrist_quick_controls_panel` | [实现] Wrist quick controls | `ComposeViewPanelRegistration` | `WristQuickControls` | 0.16 × 0.06 | 320 × 120 @320 |

驾驶舱新增 Spatial 面板。每项都没有视频 surface，视频仍由舞台持有。

| 面板 | 归属与显隐 | 输入与深度 |
| --- | --- | --- |
| `cockpit_dock` | 宿主按环境显隐，固定于近场、低于播放控制 | 空间面板命中，只发出 Dock 动作 |
| `cockpit_details` | 宿主按详情选择显隐，舱前左侧 | 独立命中，关闭时无命中 |
| `cockpit_right` | 宿主按播放列表或评论显隐，舱前右侧 | 两个内容共用一块面板。图片查看器在评论屏前 |
| `cockpit_console_controls` | 随驾驶舱显隐，固定于左侧台内缘，透视时随实体台隐藏 | 命中复位与灯光。指定复位区的射线只驱动翻盖，原点击确认负责复位 |
| `cockpit_left_danmaku`、`cockpit_right_danmaku` | 舱体两侧，跟幕布和头盔共用弹幕调度器 | 无命中，远端延伸到幕布后方并参加场景深度测试。对应信息面板可见时暂停该侧显示 |
| `cockpit_helmet_hud` | `CockpitHelmetHudSystem` 管理视野相对姿态 | 无命中，位于视觉外围 |

### 3.2 工作台模块 → 实体 → 槽位

`ImmersiveWorkbenchReducer.modules(state)` 产出可见模块集合，
`applyWorkbenchModules()` 把模块映射到实体，`WorkbenchModule.toPanelSlot()`
再映射到 core 的 `PanelSlot`（用于命中/透明度控制）。

```text
WorkbenchModule      -> 实体                     -> PanelSlot        内容
--------------------------------------------------------------------------------------
NAVIGATION           -> mr_panel                 -> SYSTEM_TOOLBAR   GlobalNavigation
TRANSPORT            -> controls_id              -> TRANSPORT        controls.xml
SHORTS_ACTIONS       -> controls_id              -> TRANSPORT        (SHORTS 呈现，未实现)
DETAIL_RAIL          -> video_selector_panel     -> CONTEXT          ImmersiveLeftPanel
VIDEO_CONTEXT        -> mode_panel               -> CONTEXT          ImmersiveRightPanel
CENTER_CONTENT       -> center_content_panel     -> BROWSE           ImmersiveCenterContentPanel
PLAYBACK_CONFIG      -> (无实体)                 -> SYSTEM_TOOLBAR   [未接线]
(舞台压暗)            -> stage_backdrop_panel     -> MEDIA_STAGE      StageBackdrop
```

可见性由 `SpatialPanelVisibilityController.setVisible(slot, entity, visible)` 统一处理：
先做 `PanelLayerAlpha` 淡入淡出，最后用 `Visible(false)` 移除命中，**隐藏同时关闭命中**。
工作台 UI 面板可见时 alpha 固定为 `1.0`；唯一的半透明层是舞台压暗层。

`shouldShowWorkbenchModule(module, visibleModules, hasDataSource)` 额外约束：
`DETAIL_RAIL` 与 `VIDEO_CONTEXT` 在**没有数据源**时即使被要求也不显示
（`hasDataSource = appState.selected != null`）。

注意 `applyWorkbenchModules()` 的 `moduleEntities` 只覆盖 `NAVIGATION` /
`TRANSPORT` / `DETAIL_RAIL` / `VIDEO_CONTEXT` 四项，`CENTER_CONTENT` 与舞台压暗层
各自单独处理。因此 `SHORTS_ACTIONS` 虽然在 `toPanelSlot()` 里映射到 `TRANSPORT`，
却**没有任何实体会被它点亮**——这是 SHORTS 通路未接入的直接证据。

[实现] `SettingsPage` 是现有中心内容的页内路由；语言页与外观页沿用同一面板的父节点、锚点、深度、显隐和命中，不注册新面板或视频输出。

---

## 4. 状态机

新增播放呈现协调契约见 4.4；它尚未参与下面三个现有 runtime 状态的流转。

沉浸式模式同时存在三个层次的「状态」，术语极易混淆，必须区分：

| 状态类型 | 类型 | 回答的问题 | 对应 UI |
| --- | --- | --- | --- |
| `ImmersiveWorkbenchState` | app 层产品状态 | 工作台是否展开、哪条内容路径 | 面板整体可见性 |
| `PlaybackCanvas` | core 层运行时交互焦点 | 正常观看时的交互画布 | 槽位请求 |
| `SearchWorkspaceRoute` | app 层内容路由 | 中心工作区显示什么 | 中心面板内容 |

三者关系：`PlaybackCanvas` 的可见槽位经 `ImmersiveWorkbenchHost.applyCanvasSlots()`
适配为 `WorkbenchEvent`，驱动 `ImmersiveWorkbenchState`。

### 4.1 `ImmersiveWorkbenchState`

```mermaid
stateDiagram-v2
    [*] --> Collapsed: 初始（visible=false，全部模块隐藏）
    Collapsed --> NORMAL: RevealTransport / OpenBrowse / OpenVideoContext / OpenFocus
    Collapsed --> SHORTS: OpenShortsControls
    NORMAL --> Collapsed: Dismiss
    SHORTS --> Collapsed: Dismiss

    state NORMAL {
        [*] --> WORKBENCH_EMPTY
        WORKBENCH_EMPTY --> BROWSE: OpenBrowse
        WORKBENCH_EMPTY --> VIDEO_CONTEXT: OpenVideoContext
        WORKBENCH_EMPTY --> FOCUS: OpenFocus
        BROWSE --> VIDEO_CONTEXT: OpenVideoContext
        VIDEO_CONTEXT --> BROWSE: OpenBrowse
    }
```

字段语义（`ImmersiveWorkbenchState.kt`）：

| 字段 | 取值 | 含义 |
| --- | --- | --- |
| `visible` | `Boolean` | 工作台是否整体展开 |
| `presentation` | `NORMAL` / `SHORTS` | 常规横版还是短视频竖版 |
| `content` | `NONE` / `WORKBENCH_EMPTY` / `BROWSE` / `VIDEO_CONTEXT` / `FOCUS` | 中心内容路径 |
| `isPlaybackConfigVisible` | `Boolean` | 播放设置浮层是否展开 |

模块派生规则（当前实现）：

```text
!visible                                  -> {}
NORMAL                                    -> {NAVIGATION, TRANSPORT, DETAIL_RAIL, VIDEO_CONTEXT}
SHORTS                                    -> {NAVIGATION, SHORTS_ACTIONS}
+ content in {WORKBENCH_EMPTY,BROWSE,FOCUS} -> {CENTER_CONTENT}
+ content == VIDEO_CONTEXT                  -> {VIDEO_CONTEXT}
+ isPlaybackConfigVisible                   -> {PLAYBACK_CONFIG}
```

> 注意：`NORMAL` 恒等加入 `DETAIL_RAIL` 与 `VIDEO_CONTEXT`，即左右两条 rail 在任何正常
> 观看状态下都保留（仅受 `hasDataSource` 约束）。这与 `PlaybackCanvas` 的
> `PLAYBACK = {MEDIA_STAGE, TRANSPORT, SYSTEM_TOOLBAR}` 语义**不一致**，见第 7 节第 4 条。

### 4.2 `PlaybackCanvas`（正常观看交互画布）

```mermaid
stateDiagram-v2
    [*] --> QUIET_WATCH
    QUIET_WATCH --> PLAYBACK: PrimaryStageAction（点击主舞台）
    PLAYBACK --> QUIET_WATCH: PrimaryStageAction（再点主舞台，toggle）
    BROWSE --> PLAYBACK: PrimaryStageAction
    CONTEXT --> PLAYBACK: PrimaryStageAction
    PLAYBACK --> QUIET_WATCH: IdleTimeout（且确实在播放）
    PLAYBACK --> QUIET_WATCH: Dismiss
    BROWSE --> QUIET_WATCH: Dismiss
    CONTEXT --> QUIET_WATCH: Dismiss
    QUIET_WATCH --> PLAYBACK: PlaybackStateChanged(暂停)
    PLAYBACK --> BROWSE: OpenBrowse
    PLAYBACK --> CONTEXT: OpenContext
```

`PrimaryStageAction` 是**主舞台上的扳机动作**，语义为 toggle，但**范围仅限
`QUIET_WATCH` ↔ `PLAYBACK`**：`BROWSE` / `CONTEXT` 下点幕布仍一律切到 `PLAYBACK`（非目标，刻意保留）。
`IdleTimeout` 在生产代码中从不派发，因此 `PLAYBACK → QUIET_WATCH` 的实际入口只有
`Dismiss` 与 `PrimaryStageAction` 两条。

派发方是 `SpatialVideoSampleActivity.onStagePrimaryAction()`（舞台点击的几何判定与控制器逃生口
`AnalogWorkbenchSummonSystem` 共用它），而它**不再对开/关分支做任何特判** —— 增删转移只改
`PlaybackCanvasReducer`。

扳机按下后做什么由**纯函数** `stageTapOutcome(...)` 决定（`StageTapDecision.kt`，有 JVM 单测），
它只产出三种结果：`TOGGLE_WORKBENCH` / `VOID_DISMISS` / `NONE`。判定顺序：

```text
!actionEnabled                                  -> NONE
工作台隐藏 + 几何命中舞台 + 未被面板遮挡          -> TOGGLE_WORKBENCH（打开；void 绝不吞掉打开手势）
工作台可见 + 射线未命中任何对象                    -> VOID_DISMISS（关闭）
工作台可见 + 几何命中舞台 + 未被面板遮挡          -> TOGGLE_WORKBENCH（关闭）
其余（含"命中任何对象"）                          -> NONE
```

按**上升沿**触发（`AnalogMediaStageTuningSystem` 按控制器分别记录上一帧的按下状态），否则按住扳机会
逐帧翻转。每侧优先选择活动物理手柄，`StageTriggerEdges` 只跟踪手柄扳机的按住状态。

[实现] 两场景的手势默认用于确认。`immersivePanelClickMask` 给本来可点击的面板补上手部握柄位，SDK 保留按钮、滑条与后续按住事件的原生锁定及派发。指向幕布时，`AnalogMediaStageTuningSystem` 把手势扳机和握柄位合为一个按住状态，只在起始边沿调用 `onStagePrimaryAction()`。指向抓取条时，由 SDK 的限定抓取体捕获，`SpatialManipulationSystem` 应用位置约束。

> **k82 的旧守卫 suppressOuterDismissUntilMs 已随 R3 一并移除**（连同
> 旧常量 OUTER_DISMISS_SUPPRESSION_MS、旧回调 onStageTriggerHeld 与 `openSearchCanvas` 处的布防）。
> 它当年存在的理由是"松手那一击会打到后方那块板"；板不可命中后，**松手不再有任何点击路径**，
> 该风险在结构上不可能发生。R1 期间为它补上的"真正每帧重新布防"（见
> [research/workbench-dismiss-hit-layer.md](research/workbench-dismiss-hit-layer.md)）也随之作废。

这两个信号取自已**按下并保持**的 `Controller.isDown`，**不是** `Controller.isPressed`：后者是 SDK 自己的
上升沿（`buttonState & changedButtons & bits`），只在按下那一帧为真，用它驱动"按住期间每帧"的回调只会
每按一次触发一次，正是 k82 那条"每帧重新布防"曾经**并未真正生效**的原因。

槽位配方（`PlaybackCanvasReducer.visibleSlots(state, theme)`）：

```text
QUIET_WATCH -> {MEDIA_STAGE}
PLAYBACK    -> {MEDIA_STAGE, TRANSPORT, SYSTEM_TOOLBAR}
BROWSE      -> {MEDIA_STAGE, BROWSE}
CONTEXT     -> {MEDIA_STAGE, CONTEXT}
最终结果     = 上表 ∪ theme 中策略为 PERSISTENT 的槽位
```

Cinema 主题（`CinemaTheme.create()`）当前的策略：

```text
MEDIA_STAGE     = PERSISTENT      TRANSPORT       = AUTO_FADE
SYSTEM_TOOLBAR  = PERSISTENT      BROWSE / CONTEXT / FOCUS  = ON_DEMAND
ACTION_SHEET    = TRANSIENT       SHORTS_DETAILS / SHORTS_COMMENTS = AUTO_FADE
```

因此实战结果等价于 `{MEDIA_STAGE, SYSTEM_TOOLBAR} ∪ 画布自身请求`，
即 `mr_panel` 在任何画布下都不会被淡出隐藏。

### 4.3 `SearchWorkspaceRoute`（中心工作区内容路由）

```mermaid
stateDiagram-v2
    [*] --> RECOMMENDATIONS
    RECOMMENDATIONS --> SEARCH_EMPTY: openSearchCanvas / AppInputField
    SEARCH_EMPTY --> SEARCH_RESULTS: submitSearch（提交查询）
    SEARCH_RESULTS --> SEARCH_EMPTY: returnToSearchEmpty（返回键）
    SEARCH_EMPTY --> RECOMMENDATIONS: closeSearchWorkspace
    SEARCH_RESULTS --> RECOMMENDATIONS: closeSearchWorkspace
    RECOMMENDATIONS --> WORKBENCH_EMPTY: 沉浸式 WorkbenchEvent.RevealTransport
    BROWSE --> WORKBENCH_EMPTY: 沉浸式选片后收起，在后台切换中心内容
    WORKBENCH_EMPTY --> RECOMMENDATIONS: 切到 2D 后作为详情页的返回列表
```

沉浸式收起 Workbench 后，左右摇杆调曲率。2D 射线悬停视频时，左右摇杆每次拨动跳转 10 秒。用户主动重定位时，水平方向与幕布中心相差 10° 以内、视线高度偏差达到 25 cm，宿主沿世界 Y 轴移动幕布中心，保留俯仰角。

辅助枚举：

| 枚举 | 取值 | 含义 |
| --- | --- | --- |
| `WorkbenchReturnTarget` | `VIDEO_LIST` / `SEARCH_RESULTS` | `WORKBENCH_EMPTY` 中央返回筹码要回到哪个列表 |
| `SearchCategory` | `SearchWorkspaceState` | 两种形态共用搜索类别。顶部显示综合、视频、番剧、影视、用户；类别数量取接口实际返回值。直播和专栏接入见 README 待办。 |
| `InputMode` | `INTERNAL` / `SYSTEM` | 当前查询框由应用内输入法还是系统 IME 接管 |
| `ViriViriDestination` | `RECOMMENDATIONS` / `VIEWER` | 是否已进入观看页 |
| `ImmersiveBrowseCommand` | `RETURN_TO_PLAYBACK` | 观看页回到播放画布的命令通道 |

`ImmersiveBrowseSessionReducer` 负责「浏览中真正选中视频 → 回到播放」这一个转换：
只有当 `session.isActive && canvas == BROWSE && previousDestination != VIEWER && destination == VIEWER`
时才 `returnToPlayback`，避免搜索/浏览时误关工作台。

[实现] 通用设置由 `ViriViriUiState.settingsPage` 单独路由，不改变 `SearchWorkspaceRoute`。2D 与沉浸式共用 `PlaybackSettingsScreen`；语言选择后仍停在语言页。

```mermaid
stateDiagram-v2
    state "SettingsPage.ROOT" as SettingsRoot
    state "SettingsPage.LANGUAGE" as LanguagePage
    SettingsRoot --> LanguagePage: openSettingsPage
    LanguagePage --> SettingsRoot: closePlaybackSettings
```

---

### 4.3.1 账号页与登录状态

[实现，B 站 legacy] 以下登录路径仅在选中平台支持 `legacyAccount` 且提供可选服务时存在。
[PlatformAppServices](../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt) 在 AppState 状态就绪后才构造 B 站账号 owner；Fake／不可用配置不创建该 owner、不读取会话 Vault 或恢复登录。导航显隐和状态命令分别准入，不以隐藏按钮代替命令检查。

[实现，app] `ViriViriUiState.accountOpen` 选择 `AccountScreen`，优先于原中心内容。
`openAccountWorkspace` 打开，`closeAccountWorkspace` 关闭；关闭后恢复原有搜索／播放目的地。
它没有向 `SearchWorkspaceRoute` 添加枚举值，也不新增 Spatial 面板。

```mermaid
flowchart LR
    GlobalNavigation --> openOwnProfileCanvas --> openOwnProfile
    openOwnProfileCanvas --> revealBrowse --> ProfileCenter["center_content_panel（显式唤出）"]
    PancakeActivity --> openOwnProfile
    openOwnProfile --> GuestProfileScreen
    openOwnProfile --> UserProfileScreen
    GuestProfileScreen -->|显式登录入口| Admission{"legacyAccount / 可选服务存在？"}
    Admission -->|支持| openAccountWorkspace --> AccountScreen
    Admission -->|不支持| Unavailable["隐藏或禁用入口 / 命令返回不可用提示"]
    AccountScreen --> AppInputField --> AppInputController
    AccountScreen --> BilibiliAccountController --> BilibiliLoginApi
    BilibiliLoginApi --> BilibiliSessionVault
    BilibiliAccountController --> BilibiliPlaybackProvider
    AccountScreen --> BilibiliLoginWebView
```

[实现] `AccountUiState` 提供忙碌、账号、人机验证、风控手机号及错误状态。
`LoginPurpose` 包含短信、密码和风控短信；后者仅在服务端要求二次验证时出现。
协议参考 PiliPlus：App 签名、区号 86、按需极验、返回 cookie_info 后再校验账号；
风控路径为绑定手机号信息 → 极验 → 短信 → 授权码换取会话。
字段临时持有手机号、密码、验证码；没有扫码依赖，也没有历史同步上报。

[实现] 账号内容 owner 是 `BilibiliAccountController`，空间生命周期 owner 仍为
`SpatialVideoSampleActivity`。parent、anchor、深度沿用中心面板及输入台；输入命中由现有
面板分派，原生字段使用同一个 `AppInputController`，网页负责自身验证交互。
关闭浏览画布会关闭账号页并取消未完成的验证。账号页没有视频 Surface 所有权。
2D 显示账号页时保留 `PlayerOutput` 的组合与输出生命周期，仅覆盖其 UI。

[实现] 会话只在受限 HTTPS B 站 API 请求中使用；媒体 CDN 不附加账号 Cookie。
`BilibiliSessionVault` 在 Android Keystore 支持下加密持久化，密码不持久化。
网页登录是显式备选；网页退出时清理其 Cookie 和 WebStorage，恢复只读取原生加密存储。
[实现] 顶栏“我的主页”打开个人页。游客及未登录时显示 `GuestProfileScreen`，登录由个人页上的显式入口打开；
自己的主页内显示“账号管理”，不再并列两个相似个人图标。
网页登录的 `webAttemptId` 绑定本次 WebView；`BilibiliLoginWebView` 最多四分钟
观察已完成的站点会话，随后仍可手动“验证完成”。只有原生 `/nav` 确认才发布账号，
取消或重开后旧回调失效。验证码重载按 View 身份替换 `AndroidView`；
校验框架导航与顶层导航分别校验 HTTPS 来源，不放宽 TLS 或访问权限。
密码保持网页掩码，仅将 Web 密码编辑器类型映射为普通安全密码类型以兼容输入法。
流程及人工验收边界见 [登录接入说明](bilibili-login.md)。

### 4.3.2 UP／用户主页与投稿返回

[实现，app] `UserProfileController` 是公开作者资料、分页窗口和滚动位置的唯一 owner；
`UserProfileState` 按 `CreatorIdentity` 存储中立 `CreatorProfile`，不通过昵称或裸 UID 推断跨平台身份。
入口经可选 `CreatorProfileProvider` 能力准入，不要求登录，也不等于支持账号动作。
`ViriViriUiState.profileOpen` 选择 `UserProfileScreen` 覆盖层；
`profilePlaybackReturn` 与 `profileReturnCreator` 记录投稿播放的返回作者身份，独立于随后查看的其他作者。
最近三个作者状态保存在进程内，每个作者最多保留五页、每页最多 30 条投稿和 128 个不透明游标书签。
页码只表示本地展示位置，实际请求复用保存的游标，不能自行拼 B 站页码；超过窗口时提示并移到窗口顶部。
`applyCreatorUploadPage` 是控制器唯一的成功提交入口：拒绝自循环或当前书签内的非相邻游标回环，保留原窗口与重试目标；合法上翻允许原相邻游标。
短／空／重复内容页有新游标时仍可显式继续，没有自动投稿预取。已释放的历史游标不能保证无限回环检测；更早游标已释放时提供返回第一页入口。
普通追加、播放返回与双宿主切换保留已加载窗口和滚动位置；进程退出或 LRU 淘汰后重新加载。
`UserProfileIdentity` 绑定完整作者身份、`sessionId` 与 `windowRevision`；所有主页回调携带
`UserProfileView`，只有恢复到前台的宿主能持有当前输入／滚动写入权。
新宿主先等待列表布局并恢复位置，再采集滚动；旧宿主暂停／销毁只释放自己的写入权。
切作者、同作者重开、窗口移动后，旧回调均不能覆盖新状态或触发投稿播放。

```mermaid
flowchart LR
    Detail["CreatorProfileEntry / CreatorIdentity"] --> CreatorGate{"creatorProfiles 能力？"}
    CreatorGate -->|支持| Open["openSelectedCreator"]
    Self["我的主页 / openOwnProfile；仅支持账号能力时"] --> Auth{"当前账号存在？"}
    Auth -->|否| Login["openAccountWorkspace"]
    Auth -->|是| Profile["openUserProfile / UserProfileScreen"]
    Open --> Profile
    Profile -->|自己的主页内账号管理| Login
    Profile --> Pages["UserProfileController / 不透明游标与本地分页窗口"]
    Pages --> Commit["applyCreatorUploadPage / 拒绝回环，保留有效窗口"]
    Pages --> Recovery["error / uploadsPaused：重试原页或重新加载第一页"]
    Recovery --> Reset["loadFirstPage / null 游标；成功后才替换窗口和书签"]
    Reset --> Commit
    Commit --> Lease["UserProfileIdentity / 前台 UserProfileView"]
    Lease --> Restore["布局后恢复位置，再采集滚动"]
    Restore --> Select["selectProfileVideo / 校验来源并保存位置"]
    Select --> Freeze["suspendUploadsForPlayback / 冻结窗口与位置"]
    Freeze --> Play["既有解析与 PlayerSession"]
    Play --> Back["returnToRecommendations / openProfileReturnCanvas"]
    Back --> Profile
    Profile --> HostBack["HostBackHandler：有 dispatcher 才注册系统返回；面板内返回仍可用"]
```

[实现] 作者资料与投稿由选中平台通过 `PlatformContentSession` 提供；B 站适配器仍使用公开 card、WBI 和受限 Cookie 协议。
资料与投稿分别提供加载、错误重试，空页与下一游标只依据真实返回呈现，不绕过权限或风控。
两类阻塞请求都由 `awaitPlatformOperation` 分离 IO worker 与 45 秒等待期限；取消不能保证终止任意不可中断 I/O，仍由当前作者、generation 与投稿 request guards 拒绝迟到发布。
切换 `CreatorIdentity` 会取消旧任务并使其 generation 失效，迟到结果不能发布到新作者。
被切用户取消的分页在重开时恢复原 `failedPage`；真实失败保留明确重试，
错误未恢复前不允许前／后翻页覆盖重试目标，但当前前台且不在加载时，独立的“重新加载第一页”仍可执行。
首页重载使用 null 游标；失败保留原窗口／书签，成功后才替换并重置滚动、错误与窗口 revision。
投稿选择会先保存位置，再由 `suspendUploadsForPlayback` 取消当前分页并通过
`uploadsRequestId` 拒绝迟到结果，冻结播放前的已加载窗口。
`uploadsPaused` 与失败分开呈现；返回主页后显示原页位置，用户明确点击继续才请求原页，
暂停期间前／后翻页不能覆盖该目标，头像和资料请求不受影响。
播放返回统一走 `openUserProfile`，
先关闭账号界面与输入，再恢复主页，避免账号覆盖层挡住返回后的列表。
`AvatarImageLoader` 复用 `ThumbnailRepository` 解码能力，最多保留 24 个结果、并发 4 个下载；
可见组件引用计数归零时取消请求，失败头像可点击重试。加载中、缺失和失败均有主题占位。

[实现] 空间 owner 仍为 `SpatialVideoSampleActivity`；parent 是现有 MediaStage 下的
`center_content_panel`，相对深度、布局和注册不变。主页只拥有面板内输入；
头像／昵称由 `CreatorProfileEntry` 处理一次打开，主页返回和投稿点击由 app state 处理。
`HostBackHandler` 仅在宿主提供返回键调度器时注册系统返回；
Spatial Compose 面板保留身份校验的页面内返回，不创建假 Activity owner。
主页没有视频 Surface。2D 覆盖层保留原 `Viewer` 和 `PlayerOutput` 的组合；
沉浸式通过 `openCreatorProfileCanvas`、`openOwnProfileCanvas` 和 `openProfileReturnCanvas`
打开既有 Browse 画布，投稿选择回到既有 Playback 画布。「我的」用 `revealBrowse`
显式唤出中心面板，即使画布已是 Browse 或驾驶舱 Dock 刚关闭「视频列表」也会打开，直接显示个人页或游客页，不切到推荐列表。
2D 返回沉浸式时，
场景初始化和宿主恢复根据保留的主页／登录路由显示 Browse，避免主页数据还在但面板不可见。
资料编辑、头像上传、私信没有实现；关注／取关见下一节，账号管理入口仍与主页入口分开。

### 4.3.3 账号互动与评论

[实现，B 站 legacy] 本节协议／UID／aid 均局限于可选 B 站服务；`legacyInteractions` 不支持时，UI 不挂载互动／关注入口，命令也拒绝执行，不能为其他平台借用 B 站会话。

[实现，app] `EngagementEntry` 在左详情栏与 2D Viewer 内显示点赞、投币、收藏图标。
点赞直接切换；投币数量确认和收藏夹选择在 2D 与沉浸式中共用模态弹窗，不切换中心路由。
`EngagementController.claimEntry` 为此提供前台宿主 lease，离开宿主或打开覆盖层即释放。
`EngagementController` 持有共享关系、收藏选择、评论草稿、分页与滚动位置。
`EngagementIdentity` 绑定 BV、aid、账号 UID、会话 revision 与页面 generation；
`EngagementView` 的评论 lease 还绑定 mode/window；详情 lease 校验当前身份与唯一入口所有者。

`EngagementMode` 保留 `OVERVIEW`、`COINS`、`FAVORITES`、`COMMENTS` 标识；前三项不再进入独立表单页。
`ViriViriUiState.engagementOpen` / `EngagementScreen` 只承载评论内容（列表、两条楼中楼预览、评论点赞、回复、删除、分页）。
沉浸式 `openEngagementCanvas` 不改变中心路由，`ImmersiveLeftPanel` 在既有左栏内切换详情／评论抽屉；
关闭恢复详情滚动位置。中心宿主 `RecommendationContent` 的 `showViewerContent=false` 时不挂载评论。
2D Viewer 仍在现有覆盖区域展示共享评论，并保留视频输出。评论不提供视频点赞／投币／收藏。
账号管理、主页、评论覆盖层互斥。互动不改变投稿返回作者身份、列表窗口和位置，也不重建播放器。

`BilibiliEngagementApi` 仅使用协议层 `EngagementSession` 的原始账号快照，cookies/CSRF 不进入 UI。
点击才发送写请求，所有视频共用一个 pending 锁。点赞即时反馈，明确拒绝时回退；
点赞／投币收到接口成功后保留确认状态，并通过 `applyAcceptedEngagement` 更新当前详情已有的真实统计；
不立即用可能滞后的关系读取覆盖成功结果。按账号／aid 限定最多 16 份确认记录，返回或双宿主接管时重新读取：
点赞给予 30 秒同步宽限，投币不降低已确认数量，服务端读取追上后移除对应确认字段。
原生 2D 通过独立弹窗承载投币枚数、同时点赞和确认操作。沉浸式投币入口由左栏承载。
投币数量上限沿用 PiliPlus：成功加载当前 BV 详情后，转载 1 枚，其他情况 2 枚；
缺少版权字段不伪造“自制”标签，尚无有效详情时提供重试。选择器默认不勾选“同时点赞”，
勾选后通过同一次投币请求提交，不额外发送点赞请求；接口明确返回未点赞时不宣称点赞成功。
收藏只选择已有文件夹。未知投币不自动重发、不因乐观状态视为成功，
新读取达到本次预期累计枚数时自动解除待确认，否则仅异常路径提供读取后明确结束待确认状态；
正常路径没有刷新核对或确认已核对步骤。
评论与删除保留原异常安全边界。未确认账本按原账号/aid/动作保留，旧完成不能发布到新身份。
评论窗口最多 100 条，另保留一个父列表快照；每主楼最多两条、每条两行预览，不递归或逐条请求。
只读嵌套预览缺少 root 时沿用已校验的外层主楼，显式冲突仍拒绝；完整楼中楼及写目标校验不放宽。
最多扫描前10项以保留两条有效且不同的预览，坏项／重复项不占名额；渲染按真实父／子评论标识分别 key。
`CommentVotes` 由 `EngagementController` 独占，`CommentActions` 从同一状态投影主列表／楼中楼主楼和子评论的
真实点赞计数、本人点赞与提交／异常状态；未提供计数用未知占位，不伪造零。预览文字／作者与“查看全部回复”
进入真实主楼，回复图标设置既有输入框目标并展开回复栏。预览不直接加载原图，完整楼中楼仍使用既有查看器。
[实现] `EngagementScreen` 的回复栏默认收拢成一行；展开／收起由身份及列表窗口内的局部 `composerExpanded` 拥有。
收起保留草稿和当前回复对象，释放输入连接；宿主暂停时收拢，切换窗口仍遵守原父列表草稿恢复。
返回／刷新为顶部图标，楼中楼不再重复显示文本返回；`PanelIconButton` 保留中文无障碍语义；返回按钮关闭悬停提示，其他图标仍使用原有无焦点悬停提示。
收藏选择区仍由 `EngagementEntry` 拥有，保存／关闭图标位于右上角，保存条件及请求协议保持原实现。
评论点赞与视频点赞使用独立目标，复用全局 pending 和原账号快照；提交前重验当前评论／宿主 lease。
最多 128 条确认／异常记录和原全局 32 条未确认账本，旧读取有代次，成功有 30 秒同步宽限，
父列表返回使用当前共享状态。未知结果仅从既有楼中楼接口读取实际目标；目标不在原页不代表失败，
异常路径可重试读取，不重发 POST。收藏夹最多 500 个，不完整响应拒绝保存。

```mermaid
flowchart TD
    Detail["EngagementEntry / 视频上下文"] --> EntryLease["claimEntry / 当前身份与宿主"]
    EntryLease --> Like["点赞图标直接切换 / 即时反馈"]
    EntryLease --> Choices["原详情内展开 COINS 或 FAVORITES"]
    Choices --> Submit["确认投币数量或保存收藏夹"]
    Drawer --> Composer["composerExpanded / 默认一行 / 回复或输入展开"]
    Composer --> Editor["AppInputField / 唯一编辑源 / 收起保留草稿"]
    Like --> Write["原账号快照 / 全局 pending / 显式 POST"]
    Submit --> Write
    Write --> Accepted["接口确认 / 关闭选择区"]
    Write --> Unknown["未知结果保留锁 / 不自动重发"]
    Accepted --> Confirmed["点赞／投币保留确认结果 / 当前统计更新"]
    Confirmed --> Reenter["返回／宿主接管 / 新读取与有界确认记录合并"]
    Accepted --> Read["收藏成功或未知结果 / 写结束后只读同步"]
    Unknown --> Read
    Read --> CoinSettled["未知投币：真实累计数达到预期才自动解除"]
    Unknown --> Recovery["仅异常投币：新读取后明确结束待确认状态"]
    Detail --> Comments["固定评论入口 / openEngagementCanvas"]
    Comments --> Drawer["engagementOpen / ImmersiveLeftPanel / EngagementScreen"]
    Drawer --> Rich["CommentBody / VideoRichText / 表情与图片"]
    Drawer --> Preview["两条预览 / 真实 root / VideoRichText"]
    Preview --> Thread["楼中楼 / 分页 / 回复 / 评论 lease"]
    Drawer --> Thread
    Drawer --> CommentAction["CommentActions / 评论点赞计数与回复图标"]
    Thread --> CommentAction
    CommentAction --> VoteOwner["CommentVotes / 账号·会话·aid·rpid / 有界状态"]
    VoteOwner --> CommentWrite["likeComment / 全局 pending / 原会话 POST"]
    CommentWrite --> VoteOwner
    CommentWrite --> VoteRead["仅未知结果：既有 thread 目标读取 / 不重发"]
    VoteRead --> VoteOwner
    Thread --> Drawer
    Drawer --> Back["closeEngagement / 原详情与滚动位置"]
    Profile["CreatorProfileEntry / UserProfileScreen"] --> Follow["FollowButton / FollowController / UID关系"]
    Follow --> FollowAPI["BilibiliEngagementApi / 会话快照 / 明确关注或取关"]
```

Owner：`EngagementController` 负责数据与动作 lease，`ViriViriAppState` 负责评论路由。
Parent/anchor：图标与选择区继承 `video_selector_panel` 或 2D Viewer；沉浸评论复用 `video_selector_panel`，
2D 评论继承 Viewer 的覆盖区域。关注按钮继承 UP 资料行／中心用户主页。
Visibility：选择区为当前详情内局部状态；评论以 `engagementOpen` 替换左栏内容，左栏隐藏时关闭。
2D 往返沉浸且保留评论时进入 Playback，显示左栏抽屉而不打开中心评论。
Input/hit-test ownership：评论仅由前台宿主取得带 mode/window 与实时路由校验的 lease；楼中楼返回主列表，再返回详情。
Input/hit-test：各既有面板内 Compose 消费输入；无新场景命中对象。
Relative depth：各面板静态位置不变，工作台 compositor index=4；video-surface ownership：无。

[实现，app] `VideoDescription` 在左栏与 2D Viewer 复用 `VideoContextState` / `VideoContextDetails.description`。
详情来自选中平台；B 站适配器的 `parseVideoContext` 承接 desc_v2 原文（缺失时回退 desc）。加载、失败重试、真实空简介分开显示，
长文支持五行折叠及有界滚动展开。详情请求代次与完整 `MediaIdentity` 检查阻止跨平台、旧视频或旧分集串内容。
`VideoMetadata` 展示真实日期、平台视频 ID（B 站为 BV）、可用版权信息和统计；详情缺失时只采用已有真实列表字段，不给其他平台伪造 BV。
`VideoRichText` 共享解析 `mm:ss`／`hh:mm:ss`，点击通过 `TextPlaybackTarget` 与 `seekText` 校验
完整媒体身份、播放请求代次和实际时长，沿用现有 `PlayerSession`，保留播放／暂停意图。
`CommentBody` 承接接口表情与图片；每条最多 48 个表情定义、9 张图片，点击缩略图打开独立查看器，失败可重试。
图片复用 `AvatarImageLoader` 的引用计数、取消读取及采样解码，`commentImages` 为独立 24 项缓存；
缩略图为采样静态图；原始动图在独立 `image_viewer_panel` 播放，见 5.7.0。

[实现，app] `FollowButton` 位于 UP 资料行和用户主页，自身 UID 不展示；未登录调用既有账号入口。
`FollowController` 按目标 UID、当前账号 UID、会话 revision 共享关系状态，最多保留 16 项读取状态，
无可见引用时取消读取。关注直接提交，取关明确确认；已拉黑仅显示状态，不隐式解黑。
写入使用原会话快照及实时前台／路由／UID准入；旧完成不能发布新身份。提交后只读校准，
未知结果不自动重发；最多 32 条未确认关系记录，达到上限拒绝新写入而不丢弃旧记录。
不实现特别关注、分组、关注列表页或私信；评论组件不承载关注按钮。
时间戳与富文本跳转已由上述共享渲染与播放目标校验实现。

布局及目标架构仍参见 [immersive-ui-low-code-architecture.md](immersive-ui-low-code-architecture.md)、
[工作台原型](prototypes/workbench/README.md) 和 [spatial-coordinates.md](spatial-coordinates.md)。

[实现，app] 右 Context rail 使用 `VideoContextState.detailsLoaded` 区分首次加载／失败与
已经成功的空详情；`loadVideoContext` 仅在请求代次和完整所选媒体身份均匹配时同时写入详情与成功标记。
同身份重试保留该标记，视频／分集身份变化时重置；局部 `tabSelection` 按含平台的媒体键保存。分区规则见 §5.4。

### 4.4 播放呈现协调契约（尚未接管 runtime）

[契约，playback-stage-core] `StageCoordinator` 接收 `StageInput`，经 `solveStageLayout`
生成 `StageLayout`，按 revision 和资源 generation 向 `StageRenderer` 提交 `StageFrame`。
`StageApplyResult` 记录资源提交结果，不表示实机画面验收通过。

```text
StageInput → StageCoordinator → StageFrame → StageRenderer（接口）
                 ↑                              │
                 └──── StageApplyResult ─────────┘
```

[契约] core 的协调器接口保持独立，不负责正式原生渲染。
[实现，app] 正式画面由 `PlaybackStageController` / `PlaybackStagePanelRenderer` 驱动，
采用 §2.2 的视频直接创建与弹幕 B 策略。没有 runtime 后端选择器。
模块边界见[playback-stage-core/README.md](../playback-stage-core/README.md)。

## 5. 面板内容结构

### 5.1 `mr_panel` — 全局导航 GlobalNavigation

```text
GlobalNavigation（Compose，MRPanel 宿主）
└── Column
    ├── Box
    │   ├── 左：viriviri 图标主页（openHomeCanvas）
    │   ├── 中：NavigationDeviceStatus（上方时钟，下方电量）
    │   └── 右：搜索、头像（无账号功能时为设置）、更多、切换 2D
    └── NavigationMoreActions
        ├── 场景入口 → EnvironmentSelector → selectImmersiveEnvironment → AppPreferences
        ├── 透视 → NavigationToggle
        ├── 明暗主题 → AppAppearance
        ├── 幕布设置与头盔刻线开关（驾驶舱）
        ├── 场景亮度滑块
        └── 画面亮度滑块
```

[实现] `MRPanel` 复用 `MediaStage` 下已有的 `mr_panel`，沿用 `SYSTEM_TOOLBAR` 的显隐、位置、深度和射线命中，无视频 Surface。`NavigationDeviceStatus` 显示系统本地时间和电量，时钟显隐由 `AppAppearance` 保存。

### 5.1.1 驾驶舱 Dock、灯光与弹幕

[实现] `ImmersiveEnvironment` 选择观影室或驾驶舱。`SpatialVideoSampleActivity` 等场景和舞台就绪后恢复保存的场景；未保存、ID 失效或驾驶舱资源不可用时使用观影室，不覆盖原偏好。独立透视开关可在两者使用，
隐藏场景网格和贴附实体控件，维持幕布及其余面板的位置。场景亮度可连续调节。天空纹理由 `ImmersiveSky` 在初始化及场景切换时绑定。下方的画面亮度用 `setImmersiveVideoBrightness` 调整沉浸式视频、弹幕、字幕与 UI 的 RGB，范围 5% 到 100%，默认 100%。幕布文字和舱侧弹幕在各自的纹理内容中调暗 RGB；`PanelLayerAlphaSystem` 处理 UI 合成层。观影室顶栏上移并前移，给下方亮度滑条留出与中心面板的间隔。驾驶舱上方继续使用 `mr_panel`，下方
`cockpit_dock` 使用线框图标和交互反馈动效。视频列表进入中心工作区，详情占左栏，播放控制使用
原 `controls_id`，展开在 Dock 上方的固定近场位置。播放列表与评论在同一右栏内互切。视频列表、详情和播放控制各自独立。
驾驶舱点击幕布或按 A 都进入 `onStagePrimaryAction`。有视频时打开或收起 `CockpitWorkbenchState` 当前组合，
首次打开播放控制、详情和播放列表。整组展开期间的 Dock 修改记入当前会话的下次组合。
单独用 Dock 临时打开面板时，状态保持在独立开关模式。没有选中视频时，只切换视频列表。接受选片后收起列表。

[实现] 驾驶舱的弹幕模式入口在 Dock。按钮显示当前模式。可选左右纵深、标准幕布和半透明头盔弹幕。
`CockpitDanmakuFrames` 为三个模式共用一套播放时钟和调度器；`DanmakuGroupDispatcher` 在左右纵深模式把滚动弹幕分到互斥的两组轨道，固定弹幕留在幕布。
退出驾驶舱时弹幕回到标准幕布模式，字幕继续由舞台绘制。Header 左侧为 viriviri 主页入口，中部上下两行显示时间与电量，右侧保留搜索、我的、更多和 2D。
更多提供独立透视开关、场景及画面亮度和二级场景选择。两条栏空闲时半透明，指向时增强轮廓。

### 5.1.2 手腕快捷面板

[实现] `SpatialVideoSampleActivity` 在舞台就绪后创建 `wrist_quick_controls_panel`。`WristAttachedSystem` 用本地左手或左手柄的追踪姿态换算到手背侧的表位，腕板以几何中心为锚，从该表位朝头显偏移 7 cm。前景且姿态可用时，用偏移后的中心按头部前方的距离与视角判定显隐，显示与隐藏的边界不同以防抖。腕板不挂到舞台或驾驶舱锚点，也不依赖工作台是否展开。它与普通 UI 面板使用相同绘制优先级；不继承幕布的深度或形变，无视频 Surface。

[实现] `WristQuickControlAccess` 在应用启动时默认锁定。`WristQuickControls` 在锁定时只接受长按 650 ms 后松开的解锁动作，解锁后提供手动上锁按钮。隐藏、换输入源或切到 2D 都只取消旧手势，不重置本次应用运行中的锁状态。腕板隐藏后不再接收命中，也不遮挡工作台或幕布。原生面板统一处理命中（手柄扳机、手势捏合）；A 键不触发腕板，不用第二套射线或抓取监听器。

腕板和驾驶舱的灯光键只选择目标亮度，沿用「场景亮度」滑条的 `setImmersiveBrightness()`；开启时恢复上一次非零场景亮度，透视时不可用。弹幕与播放条共用播放器会话的显隐状态，不改变幕布／舱侧／头盔模式。复用 `resetStageYToDefault()` 恢复当前场景的默认幕布位置，不改变尺寸、曲率或播放。见[实机检查](device-acceptance.md#wrist-001手腕快捷面板)。

### 5.2 `video_selector_panel` — 左 Detail rail

```text
ImmersiveLeftPanel（MoviePanel；既有 video_selector_panel）
├── engagementOpen → EngagementScreen（评论抽屉；无视频互动控件）
│   ├── CommentBody → VideoRichText + 表情 + 独立原图查看器入口
│   ├── 两条楼中楼预览 → 真实主楼 / 保留父列表位置
│   ├── CommentActions → CommentVotes（评论点赞计数 / 回复图标）
│   └── 楼中楼 / 既有回复输入 / 分页 / 返回详情
└── 否则 → ImmersiveVideoDetailPanel → WorkbenchPanelShell（保留详情滚动）
    ├── Column(weight=1, verticalScroll)
    │   ├── WorkbenchSection
    │   │   ├── WorkbenchTitle
    │   │   ├── VideoMetadata（真实统计、日期、平台视频ID、可用版权信息）
    │   │   └── EngagementEntry（legacyInteractions 支持时：点赞／投币／收藏）
    │   ├── CreatorProfileEntry → UserAvatar + 昵称主页入口（creatorProfiles）+ FollowButton（legacyInteractions）
    │   ├── TextButton（投稿播放时返回用户主页）
    │   └── VideoDescription → VideoRichText（加载／错误／空态与长文展开）
    └── WorkbenchFooterAction（legacyInteractions 支持时：评论）
```

### 5.3 `center_content_panel` — 中心工作区

`ImmersiveCenterContentPanel` 固定以 `showViewerContent = false` 调用
`RecommendationPanel`，即中心面板承载列表、搜索、账号、资料、设置和观看历史。评论位于左栏。

`ImmersivePanelFrame` 为中心和左右内容区提供顶部留白和圆角裁切。首页和搜索保留透明外壳及局部卡片，资料、账号、历史、设置和左右侧栏具有实色底。中心各页共用右上角「返回视频」，仅在选中视频时出现。Compose 接收按钮的射线点击，`returnVideoFromImmersivePage` 由 `SpatialVideoSampleActivity` 关闭历史并发出 `Dismiss`，工作台进入 `QUIET_WATCH`。该动作复用中心面板在舞台下的既有父节点、锚点、显隐、深度与命中，无视频 Surface。

收起归属分两层：

- **面板外**：工作台可见时，**指向虚空**（扳机射线未命中任何对象）即收起 ——
  `StageTapOutcome.VOID_DISMISS`，见 4.2。场景节点 `WorkbenchOuterDismiss` **不再是命中层**（见 2.3），
  因此它不参与这条路径。
- **面板内**：仅当路由为 `WORKBENCH_EMPTY` 时，点击空白才收起 —— 空视频列表本身等价于一张
  背景面。处于内容路由（`RECOMMENDATIONS` / `SEARCH_RESULTS` / `SEARCH_EMPTY` / 详情）时空白
  保持惰性，避免一次误触把 Workbench 关掉。判定写在 `CenterContentWorkspace` 的
  `isBlankSpaceDismissable`，回调经 `ImmersiveCenterContentPanel` 由 Activity 注入
  （`dismissWorkbenchFromCenterContent(source)`，`source` 仅用于 trace 区分两条入口）。

**舞台扳机的松手一击不会收起 Workbench。** 主操作由 `AnalogMediaStageTuningSystem` 与 `StageRayTargeting` 处理几何判定，
两场景的舞台射线反馈由 SDK 绘制。R1 期间（2026-10-07）曾发现：「按在幕布上、松手时仍指向幕布」这一击的
**松开事件会绕过幕布打到后方的 `WorkbenchOuterDismiss`**，被误读成"点了工作台外部"；当时的防线是
`suppressOuterDismissUntilMs` 时间窗 + 每帧重新布防。

**R3 之后该防线连同它的存在理由一起消失了**：那块板已 **不可命中 + `Visible(false)`**，松手不再有任何
点击路径可以落下。因此旧守卫 suppressOuterDismissUntilMs、旧常量 OUTER_DISMISS_SUPPRESSION_MS、
旧回调 onStageTriggerHeld 与 `openSearchCanvas` 处的布防**已全部移除**，而不是"保留但无用"。

关闭现在有两条**各自独立**的显式路径，且都汇入同一个入口 `dismissWorkbenchFromCenterContent(source)`
（`source` 仅用于 trace 区分）：

1. **舞台 toggle**：`PrimaryStageAction → PLAYBACK → QUIET_WATCH → WorkbenchEvent.Dismiss`（见 4.2）；
2. **虚空点击**：`StageTapOutcome.VOID_DISMISS → dismissWorkbenchFromCenterContent("voidTap")`。

舞台门控在 2026-10-07 拆成两个：**摇杆**（缩放/曲率）仍受 `isStageInputEnabled()`（即
`!workbench.visible`）约束 —— 面板下方活着的摇杆会让面板不可用；**扳机**走独立的
`isStagePrimaryActionEnabled()`，在工作台可见时**保持放行**（否则工作台可由舞台打开、不能由舞台关闭）。
`StageRayTargeting` 是纯几何判定、看不到拦在前方的面板，而面板自己也吃同样的扳机
（`video_selector_panel` 的 `PanelInputOptions` 含两个 Trigger），因此扳机 toggle 另有一道
"射线下方是否已是交互面板"的守卫；该守卫无法静态确证，放在 DEBUG 开关
`stage_tap_guard_button`（默认 ON，release 恒为 ON）。

```text
ImmersiveCenterContentPanel → RecommendationPanel → CenterContentWorkspace
└── Column [16dp 内边距, 空白点击 = 仅 WORKBENCH_EMPTY 路由下收起]
    ├── Header（按 route 互斥）
    │   ├── WORKBENCH_EMPTY
    │   │   └── 居中 TextButton   [视频列表] 或 [搜索结果]（openPlaybackReturnRoute）
    │   ├── RECOMMENDATIONS / SEARCH_RESULTS
    │   │   └── VideoListFilterBar
    │   │       ├── 顶栏：搜索结果左上返回、编辑关键词；2D 全局操作在右上
    │   │       ├── 内容区：类别、排序、更多筛选、刷新／回顶、布局切换
    │   │       └── 行 2（展开或有筛选项时）：日期 不限/今天/本周/本月 · 时长 不限/短片/中等/长视频
    │   └── SEARCH_EMPTY
    │       └── CenterWorkspaceHeader：搜索图标 + 查询筹码 + [键盘] + [语音] + [返回]
    └── Body（按 route 互斥）
        ├── RECOMMENDATIONS / SEARCH_RESULTS
        │   └── VideoListPanel
        │       ├── 网格态：LazyVerticalGrid(3 列) → RecommendationCard
        │       ├── 列表态：LazyColumn → RecommendationRow
        │       └── 尾部：PaginationStatus（加载更多 / 错误 / 没有更多视频）
        └── SEARCH_EMPTY
            └── SearchDiscoveryContent
                ├── 搜索历史（自动换行 + 逐条删除 + 展开/收起 + 清空）
                └── 热搜（自动换行 + 刷新）

全局消息由宿主覆盖层呈现，见下文。
```

[实现] `ViriViriAppState` 持有全局消息队列，`AppPlaybackLifecycle` 指定当前可见宿主。2D 根页面与沉浸中心面板通过 `AppMessageOverlay` 呈现 `TransientMessageHost`。沉浸中心面板隐藏时，消息绘制在现有 `danmaku_overlay_panel` 的上方区域，无独立锚点、深度调整、命中区或视频 Surface，画面截图只捕获其弹幕和字幕。

搜索发现区可纵向滚动。`ViriViriAppState` 负责通过 `clearSearchHistory` 更新已保存的搜索词和展开状态，沿用当前中心面板的锚点、输入和显隐，无视频 Surface。

卡片构成：

```text
RecommendationCard              RecommendationRow
├── Box 16:9 封面              ├── MediaThumbnailFrame
│   ├── 缩略图（Loading/Failed/Ready） │   └── ContentAccessBadge
│   ├── ContentAccessBadge 左上  ├── 标题
│   └── 时长角标 右下            ├── UP 主
├── 标题（2 行）                └── 时长
├── UP 主
└── 播放量 · 点赞数
```

### 5.4 `mode_panel` — 右 Context rail

[实现] owner 为 `ViriViriAppState`，`ImmersiveRightPanel` 只展示状态并发出选择／重试回调。
复用原舞台根、静态位置、父子关系和 `PanelSlot.CONTEXT` 可见性／输入策略；相对深度未改变。
不创建新实体，不拥有视频 Surface。使用 Compose 注册，画布361×464 dp @800，匹配左 rail 比例。
`ContextTab` 只控制浏览内容，播放队列由选片和播放模式更新。同一视频切分 P 时保留已选标签。
分类、筛选和右栏共用 `WorkbenchSelectionTab`，使用减弱后的重点色底和对比足够的文字。

```text
ImmersiveRightPanel -> WorkbenchPanelShell
├── 默认分区（先能力准入，再读取当前完整媒体身份的详情）：
│   ├── 支持相关视频，且不支持详情或已成功详情无多分集／合集条目 → 相关视频
│   └── 其余 → 合集；不支持的 tab 禁用并标明原因
├── 页头与列表共用一层面板底色，页头在圆角顶边内留出卡片内边距，2D 可加入评论
│   ├── 合集 / 相关视频：同时可用时等宽；确认无合集时移除合集入口；只有相关视频时显示同名标题
│   └── 播放顺序：有播放列表时显示；与内容标签共用选中样式
└── LazyColumn（无 footer）
    ├── 视频加载／播放失败状态、重试
    ├── 合集 tab：分集（分P）+ 当前视频的合集分组
    │   ├── ContextVideoRow：分集缩略图 + 标题 + 时长，完整身份匹配时高亮
    │   └── ContextRecommendationRow：合集集数／分组 + 完整视频卡片，当前播放项高亮
    └── 相关视频 tab：所选平台返回的相关推荐，包含加载／错误重试／空态
        └── ContextRecommendationRow：16:9封面／时长 + 两行标题 + 作者 + 播放量／弹幕数

ViriViriAppState
├── videoContext -> VideoContextState（完整MediaIdentity；详情与相关分别加载、分别失败）
│   └── detailsLoaded：当前身份详情成功后置 true；同身份重试保留，新身份为 false
├── selectContextPart(MediaIdentity) -> Recommendation.withPart -> 新ContentPlaybackRequest
│   ├── PlaybackSource -> PlatformMediaSourceFactory -> 原PlayerSession
│   └── DanmakuDataSource -> 当前请求的DanmakuStreamSource
└── selectContextVideo -> 新身份详情与相关推荐，保留中心浏览来源和滚动位置
```

`VideoContextDetails` 由所选平台提供；B 站适配器仍读取稿件分P及UGC合集，不把首页推荐列表伪装成相关推荐。
当前“合集”包含平台提供的分集和合集，不增加用户自建跨平台媒体列表、自动连播或队列接管。
[实现，app] `tabSelection` 按完整 `MediaIdentity` 保存手动偏好，列表项使用其 `stableKey`；未手动选择时，
先检查详情／相关能力，再在 `detailsLoaded` 为 true 且完整身份匹配时按实际分集／合集内容选择默认标签。
首次加载或首次失败不判空；同身份重试沿用已成功详情，因此相关推荐重试不跳回空合集。
相关推荐保留加载、空态和失败重试，不支持的能力各有提示。原生 2D 的详情模式复用 `ImmersiveRightPanel` 显示固定宽度的合集、评论和相关推荐标签。合集列表上方固定单P循环、顺序播放和播完暂停选择器，全屏时收起右栏。共享选片和播放返回沿用媒体身份与列表位置。两种形态共用 `CollectionPlaybackMode` 和播放器结束事件，模式选择固定在选集和相关视频上方。选集顺播先找下一 P，再找合集下一集；相关视频按当前列表的剩余顺序播放。
请求检查代次与完整身份，旧视频／旧分集／旧重试不能覆盖新选择；分集 ID 无需转为数字 CID。
`appliedDanmakuRequest()` 校验已交给唯一播放器的完整媒体身份与代次，`DanmakuOverlayProps.playbackRequest` 重建 runtime 与帧时钟。同视频切分集、同媒体重试或清晰度变化先关闭旧请求；解析尚未完成或失败时不把新媒体弹幕叠到旧播放器时钟。

显示比例、画布预设和重置高度／平面由 Transport 的设置菜单承载。2D 入口由全局顶栏承载。
弹幕 Z、合成顺序及遮挡保护只在显式开启调试的 Debug 会话中出现，见[设备调试流程](quest-device-debug-loop.md#舞台调试项)。原 500 ms 遥测轮询随旧宿主移除。
右 rail 不再承载调试占位，旧XML资源没有运行时注册。
设计依据及范围见 [right-context-rail.md](right-context-rail.md)。

### 5.5 `controls_id` — Transport

```text
controls.xml（LinearLayout, toolbar_bg）
├── Row 1 [高 44dp]
│   ├── browse_button      浏览（openBrowseCanvas）
│   ├── back_button        上一个视频（selectAdjacentRecommendation(-1)）
│   ├── play_pause_button  播放 / 暂停
│   ├── forward_button     下一个视频（selectAdjacentRecommendation(1)）
│   ├── volume_button      音量（点击弹出音量菜单，文本为紧凑标签）
│   ├── quality_button     清晰度（文字按钮，弹出清晰度菜单）
│   ├── speed_button       倍速（弹出倍速菜单）
│   ├── danmaku_button         弹幕开关
│   └── stage_settings_button  显示设置（比例／画布预设／重置）
└── Row 2 [高 32dp]
    ├── elapsed_time  当前时间
    ├── seek_bar      进度拖动
    └── duration_time 总时长
```

Transport 没有标题：当前视频标题属于 Context / Detail 内容。
弹出菜单（音量 / 清晰度 / 倍速 / 显示比例 / 画布大小）由播放控制按钮触发，复用 `immersive_playback_tools` 的空间浮层。两场景的选项面板都挂到 `controls_id`，横向对齐触发按钮，面板保持直立。下边缘高过控制条上缘 6 cm，并朝幕布方向退 10 cm。设置、清晰度和倍速使用 158 dp 宽的竖列。射线仍由 SDK 命中面板、Compose 处理点击；`ImmersivePlaybackToolsView` 只在选项列表打开时把 SDK 的纵向滚动交给当前列表，不交给 `AnalogMediaStageTuningSystem`。音量浮层宽 104 dp，继续使用竖滑条，拖动实时生效。选项打开时，播放控制保持可见。

设置菜单的 CC 子菜单提供「关闭」和字幕语言选择，2D 的 CC 图标与更多播放设置进入同一份 `PlaybackCaptions` 状态。`SpatialVideoSampleActivity` 为 `controls_id` 内的 `danmaku_button` 绑定原生点击，复用 `PlayerSession` 状态。按钮沿用播放控制栏的父节点、锚点、显隐、相对深度和命中通道。

[实现] 沉浸式播放工具由 `SpatialVideoSampleActivity` 管理，首次使用时创建面板，无独立视频 Surface。进度预览、空降与盯帧挂回视频舞台并沿用原来的定位。预览态不命中；空降只隐藏播放控制并解除其命中，精细定位沿用自己的摇杆输入。拖动进度时读取附近关键帧，松手提交。
盯帧使用既有面板中心等比缩至注册尺寸的 86%；逻辑布局、锚点、深度和 SDK 命中归属不变。同一实体切回其他工具时恢复原尺寸，不缩放原生 2D 面板。

[实现] 驾驶舱与观影室共用盯帧隔离规则：保留视频、盯帧工具与可选的幕布字幕／弹幕，隐藏其他面板和压暗层，禁止命中隐藏的面板和抓取幕布。驾驶舱的侧轨／头盔弹幕暂时改为幕布输出，不更改原模式。暂停回调不改变原工作台布局，退出时按原选择恢复。盯帧「暂隐」只隐藏盯帧工具，其他面板继续隔离；点击幕布或按 A 恢复工具，保留步长、字幕和弹幕开关。

截图读取现有视频 Surface，并按视频边界合成舞台叠加层。播放时弹幕使用覆盖完整 16:9 舞台的透明颜色网格，竖屏视频仍按原比例居中。视频承载面保持不可命中，幕布点击由舞台几何计算。
同一时刻只显示一个播放设置浮层。

### 5.6 `input_method_panel` — 近场输入台

[实现] `ImmersiveInputPanelHost` 是独立输入组的定位策略和显示唯一拥有者，
由 SpatialVideoSampleActivity 绑定场景预置节点及前后台生命周期。父节点为
`InputMethodAnchor`，不继承 MediaStage 的位置、缩放、曲率或显示状态；不拥有视频 Surface。
AppInputController 管理唯一活动编辑目标及 INTERNAL / SYSTEM 输入模式。
仅前台宿主存在有效活动目标、visible 为真且模式为 INTERNAL 时显示；不依赖搜索路由。
每次打开按当前头部水平朝向重算 X/Z/yaw；默认前方 0.42m、头部下方 0.25m。
缺失有效头部朝向时继续隐藏。`InputPanelPlacementSession` 仅在进程内保留手动高度，
距当前头部推导的默认高度不超过 0.40m 才复用，否则丢弃。
`InputPanelDistanceProfile` 按键盘中心到头部投影的水平距离计算倾角和尺寸（0 不指眼前）：
0–0.24m 水平；0.24–0.36m 平滑立起至相对水平 70°；0.36–0.50m 保持；
0.50–0.75m 平滑立起至 90°，整台宽 0.44m 增至 0.68m。
抓取时中心半径限制在 0–0.75m；松手后位置、yaw、倾角及尺寸全部冻结。
仅呼出、拖拽及松手收尾时采样头部并更新 yaw、倾角及尺寸；零距离保留最后有效 yaw，roll 恒为零。
SDK 手势约束及通用轴配置锁定用户旋转和缩放；`InputPanelDeformer` 计算朝向、倾角、子面板 Scale、抓取条偏移及 collider，`SpatialManipulationSystem` 校验后统一提交。宿主只管理显示、呼出请求和代次。
键盘主面由 `InputConsoleStyle` 提供独立不透明圆角外壳。候选条的首项与预览选区使用重点色填充及配对前景。键盘样式沿用既有面板的父节点、锚点、显隐、深度与输入所有权，无视频 Surface。
拖动面板改为两个半透明圆形图标：左抓手、右复位。仅左圆形有独立抓取 collider，右侧复位按当前朝向重摆；隐藏和暂停禁用抓取及面板命中。
`SpatialManipulationSystem` 对输入组及主幕布抓手统一处理 trigger／握柄，任一新按下开始、配置按键全松开结束。控制器模式只认自定义会话，不以原生 Grabbed 状态否决移动或触发变形；输入台与幕布抓取条的手势拖动使用 SDK 位移提案，统一经操作系统校验并提交。`SpatialManipulationBinding` 配置目标根与命中抓手，`ManipulationConfig` 配置输入、操作、轴、参考系及范围。详见[应用组件说明](components/app.md)。
搜索显式进入通过 `SearchWorkspaceState.inputRequestId` 请求一次初始化；RESUMED 字段经 `claimSearchInputRequest` 消费后调用 `InputFieldHandle.initializeInternal`，清除临时组词和候选，保留搜索文字和选区，并请求按当前朝向重摆。重组、结果刷新及手动切换输入法不重新消费。
输入回调及排队命令校验当前显示代次，旧宿主或收起前的回调不能向重新打开的面板提交输入。
Compose 按键不请求编辑焦点，字段卸载时释放连接。空间键盘和抓手两个纯工具窗口由 `NonFocusableToolPanelWindow` 设置为不可取得窗口焦点，但保留触摸；注册回调及新根视图 attach 生命周期应用策略，旧根回调不能修改新窗口。字段窗口保持可取得焦点。2D 宿主复用同一内容；键盘头部常驻系统键盘按钮，通过 `AppInputController.requestSystem` 转发至活动字段的 `InputFieldHandle.system`。字段在模式重组后恢复 Android View／Compose 焦点，由平台输入会话打开系统输入法；按钮只在转发前检查显示代次及宿主准入，后续交接由字段自身的准入和请求身份约束。隐藏的内置键盘不拥有焦点恢复。系统请求在新拦截器重组前不恢复焦点；`AppInputController.connect` 拒绝系统模式下的旧内置会话接线，避免改变代次并取消本次交接。
[实现] `AppInputField` 在原字段旁显示系统请求进度；3 秒后转手动重试／内置入口，不延迟平台启动，不以连接创建推断系统键盘已显示。反馈绑定本次请求、活动目标、准入及前台生命周期，同一字段调整光标时沿用当前输入模式。登录的“下一项”把所选模式带到下一字段。
[实现] `AppInputField.readoutLabel` 对搜索和评论 TEXT 字段启用；字段向 `AppInputController` 提供
有界只读 `InputReadout`（围绕活动光标最多 1000 个 UTF-16 单位，标签最多 80 个单位，窗口两端保留代理对完整性），通过独立 flow 交给
`AppInputConsole`，不进入 `InputUiState`／全局状态。`InputTextReadout` 显示可横向浏览、自动跟随光标的文字预览，
选区着色、组词下划线，不是输入框，不接管编辑或焦点。密码及登录字段不启用。
隐藏／断连／字段释放／系统键盘接管时清除预览，旧宿主不能释放新宿主的编辑焦点；
评论字段与排队输入都校验当前 lease。多行 Enter 只完成组词或换行，发送仍须显式点击发送图标。

```text
AppInputField（字段拥有 TextFieldValue / 光标 / 选区）
    ↓ 生命周期绑定的 InputConnection
ImmersiveInputPanelHost（显示/呼出请求）→ SpatialManipulationSystem（输入/约束/唯一提交）→ InputMethodAnchor
                                               ↑ InputPanelDeformer（朝向/倾角/尺寸/碰撞范围）
AppInputController ← AppInputConsole ← ImmersiveInputMethodPanel / PancakeActivity
    ├── InputReadout（字段只读投影）→ InputTextReadout → CinemaInputConsole.header
    ├── InputUiState（连接／组词／可见性，不含文档）
    ↓ InputComposer → InputEngine → WolvicInputEngine
    ├── 简体拼音：google_pinyin.db + domain_pinyin.db（构建时生成，离线查询）
    ├── 英文：直接输入
    └── 日语：Romaji → OpenWnn 假名及候选（离线）

NonFocusableToolPanelWindow → input_method_panel / input_method_grab_bar_panel（保留触摸、不取得窗口焦点）
系统键盘按钮 → AppInputController.requestSystem（当前 epoch / 宿主准入）
    → InputFieldHandle.system → AppInputField（字段焦点 / 平台输入会话）→ 系统输入法

AppInputConsole → CinemaInputConsole（showQueryField = false）
└── SpatialPanelShell
    ├── header：InputTextReadout（搜索／评论只读预览，登录仅显示字段标签） + 系统键盘按钮
    ├── mainArea
    │   ├── 资源错误时提供重试及系统输入法；搜索和评论在顶部显示组词
    │   ├── SearchCandidateStrip / 展开候选覆盖层
    │   └── SearchInputMethodBoard
    │       ├── 数字区：普通键面 7-8-9 起排；手机号和验证码使用 1-2-3 起排的大数字盘
    │       ├── mainRows：QWERTY / 符号层，空格权重 4
    │       │             语言键轮换 中 → eng → 日；键位和尺寸保持
    │       └── actionKeys：退格 / 当前字段主动作 / 收起
    └── footer（动作列存在时不渲染；保留通用回调）
```

| 术语 | 类型 | 层与说明 |
| --- | --- | --- |
| 输入状态 | `InputSession` / `InputAction` / `InputComposition` / `InputEdit` | [实现] core 中的组合状态及平台中立编辑命令，不持有文档 |
| 输入转换 | `InputComposer` / `InputEngine` | [实现] core 转换语义及引擎接口 |
| 候选 | `InputCandidate` / `CompositionRange` | [实现] 唯一标识与原始组合消耗范围 |
| 输入目标控制 | `AppInputController` / `InputUiState` | [实现] app 中唯一活动连接、代次隔离及可见状态 |
| 通用字段 | `AppInputField` / `InputFieldHandle` / `InputFieldOptions` / `InputFieldKind` | [实现] app Compose 桥接，显式系统 IME，密码遮蔽及禁止预测 |
| 布局 | `InputKeyboardLayout` / `InputKeyboard` / `InputKey` | [实现] 原有布局独立于引擎 |
| 语言及模式 | `InputLanguage` / `InputShift` / `InputLayer` / `InputMode` | [实现] 中英日、上档、符号层和系统接管 |
| 词库引擎 | `WolvicInputEngine` / `PinyinCandidates` | [实现] input-method-engine 模块，SQLite 与 JNI 串行运行 |

空格在中日组合期间选首候选且不额外加空格；Enter 先上屏拼音/假名，
无组合时执行字段动作。搜索优先展示完整匹配的领域词，评论优先展示基础词库的完整匹配。候选只消费声明范围。系统回写不自动发起搜索。
搜索按钮先完成组合再提交。维护者可按[词表导入说明](../input-method-engine/README.md#维护领域词表)追加 TXT 或 TSV；构建时生成领域库和待复核清单。

### 5.7 舞台覆盖层

```text
stage_backdrop_panel（StageBackdrop）
└── Canvas → drawRect(Color.Black, alpha = 0.42)     工作台出现时压暗 MediaStage

danmaku_overlay_panel（createStageDanmakuMesh 直接采样 Compose 纹理，完整 16:9）
├── Text（playbackCaptionText，按实际视频内容底边定位）
└── Canvas（DanmakuOverlay，读取当前模式的同一份运行时帧）
    ├── 上部 85% 可绘区域（clipRect + danmakuBaseline，38px 基础字体 / 4px 描边）
    │   ├── SCROLLING    12 条泳道，6s 从右向左
    │   ├── TOP_FIXED     3 条泳道，4s 居中固定于可绘区域上方 24%
    │   └── BOTTOM_FIXED  3 条泳道，4s 居中固定于可绘区域下方 24%
    └── 底部 15% 不绘制弹幕，留给 CC 字幕
```

[实现，app] 字幕层仍挂在 `MediaStage`，与弹幕共用覆盖层的显隐与相对深度，无射线命中或视频 Surface。`PlaybackCaptions` 管理当前分 P 的字幕语言、选中项和字幕时间轴；内嵌字幕取自 Media3，B 站外部字幕在打开语言菜单时查询，选择后才获取时间轴。盯帧的字幕按钮控制所选字幕在画面和导图中的显隐。

[实现，app] 数据进入覆盖层前走平台窗口接口，源构造不做网络 I/O：

```text
ContentPlaybackRequest（MediaIdentity + generation）
  -> PlatformContentSession.danmakuSource -> DanmakuDataSource
     -> DanmakuStreamSource（窗口在途去重、预取、事件与测量缓存）
        -> 每个 DanmakuCanvasRuntime（到期判定与 seek 重建）
           -> DanmakuGroupDispatcher（输出组 + 首个可用轨道）
              -> CockpitDanmakuFrames（每条只投向幕布、单侧轨或头盔）
```

`DanmakuOverlayProps.playbackRequest` 是已应用身份及代次的组合重建键，由 `appliedDanmakuRequest()` 准入；解析中或失败后为 null，不创建或绘制新媒体弹幕。旧代次回调不能取得新 stream。
`windowDurationMs` 为 100 ms–1 小时，`loadWindow` 使用对齐的毫秒半开区间；B 站 6 分钟分片只在适配器内换算，Fake 为 10 秒。
失败与成功空窗分别记录。普通窗口在失败后按 1 和 2 秒退避重试；仅弹幕可见且视频播放时，当前窗口可在失败后再按 15 和 30 秒恢复。
已开始的 I/O 超过 45 秒可替换，排队中或成功为空的窗口不会触发恢复。每窗最多五次，结果按窗口尝试身份提交。
`reset()` 清缓存、度量与预算并推进 generation，`close()` 终结但不关闭共享 executor。两者均阻止旧 I/O 迟到发布；异步成功结果补接最近事件。
窗口恢复由共享数据源在本次播放中完成。曲率、落点和纹理视差沿舞台渲染链排查。

[实现] 合成层的排序配置在 settings → `toPanelConfigOptions` 时写入。
幕布文字不参与合成层 `zIndex` 排序；创建与 UI reshape 共用各自的 settings：

```text
stageVideoPanelConfig → 视频 1
settingsCreator → withLayerOrder → PanelSettings.toPanelConfigOptions
                                  ├── 压暗层 2
                                  ├── 工作台 UI 4（Activity / Intent / XML / Compose）
                                  └── 独立图片查看器 5（ImageViewerPanel）
stageOverlayPanelSettings → configureStageDanmakuPanel → 透明颜色网格（两场景）

主场景透明材质按 PlaybackStageTransparency 排序（保留各自的混合和深度测试）：
压暗层开孔（-3） → 幕布文字颜色网格（-2） → 工作台与图片查看器开孔（-1）
    → SDK 原生落点（默认 0，不由 PlaybackStageTransparency 管理）
```

SDK 0.13.2 的这些 typed registration 不执行追加的 config modifier；旧版注册回调方案
在 `2f1a487f` 被用户实机拒绝，幕布组依旧覆盖工作台。本轮直接写入 settings 转换结果，
不依赖 GLXF 加载后延迟 reshape。展开工作台仅显示压暗层，不停止弹幕数据与播放时钟。
[实现] `PlaybackStageTransparency` 保留 SDK 的透明开孔网格、着色器和合成层，只调整开孔与文字在主场景里的透明绘制顺序。静态父子关系、显隐和输入不变；头显上的叠加效果待复验。

两条覆盖层都是 `MeshCollision.NoCollision`，只渲染、不吃射线；
压暗层默认 `Visible(false)`，弹幕层初始隐藏，首个完整几何提交后显示。
视频时间控制弹幕准入和跳转重建。弹幕飞行与固定文字停留使用 `DanmakuFlightClock` 的实际播放时间，暂停和缓冲时冻结。头盔模式的字形缩小至原来的 78%。
`DanmakuRenderConfig.showArea` 默认 0.85，作用于全部弹幕类型；固定底部弹幕上移到可绘区域内。
`danmakuBaseline` 计入字形上下边界和半描边宽，Canvas 再裁剪保证大字号不侵入预留区。
字体与测量缓存共同使用 `DANMAKU_TEXT_SIZE_PX` / `DANMAKU_OUTLINE_WIDTH_PX`，
只调整文字像素和排布，不改变面板 shape、Surface、曲率或视频更新频率。

### 5.7.0 `image_viewer_panel` — 独立图片查看器

[实现] `CommentImageViewer` 由 MSE v16 授权，初始隐藏，宽 0.95 m、高 1.10 m。
`bindImageViewerPanel` 将场景本地姿态挂到左轨，保持前方 8 cm；跟随左轨与幕布组移动。
owner 为 `ImageViewerController`（来源、请求、导出、播放意图及独占 Drawable 绑定状态）及宿主的 `syncImageViewerPanel`
（唯一空间可见性与命中 owner）。显示条件为图片来源存在且 DETAIL_RAIL 可见。
查看器显示时凭借前方深度成为重叠区域的最近原生命中目标。左轨保留注册时的原生命中，查看器隐藏后由可见性退出命中。详见 [沉浸式射线命中排查](immersive-ray-hit-troubleshooting.md)。
默认排序为 UI 的 4 之前景层 5，无视频 Surface，无 PlayerSession 或媒体几何调用。

```mermaid
flowchart LR
  CommentBody -->|原图点击，原评论租约校验| openCommentImage
  openCommentImage --> ImageViewerController
  ImageViewerController -->|原始文件 + 有界预览| ImageViewerPanel
  ImageViewerController -->|唯一解码资源| ViewerAnimation
  ImageViewerPanel -->|播放/暂停图标| togglePlayback
  togglePlayback --> ViewerAnimation
  pauseHost -->|后台或隐藏时停止并撤销宿主| ViewerAnimation
  ImageViewerPanel -->|沉浸式| image_viewer_panel
  ImageViewerPanel -->|2D| PancakeScreen
  ImageViewerPanel -->|显式保存| saveViewerImage
  ImageViewerPanel -->|显式分享| viewerShareIntent
  viewerShareIntent --> ImageFileProvider
```

[实现] 原图来源为评论接口图片地址，缩略图仍走 `commentImages`；查看器只保留一个当前原图，
文件上限 24 MiB，预览边长最多 2048，至多 400 万像素；不保留用户图片历史。
每次打开更换 token，加载与导出可取消，迟到结果不得覆盖新图片。
按钮以独占 RESUMED 宿主租约准入，分享回到同一宿主前再次校验；切视频、账号或评论窗口失效会关闭。
关闭查看器保留评论组件、已加载内容与列表位置；2D/沉浸式共用控制器，不改变视频输出。
`ViewerAnimation` 为 GIF／动态 WebP 接入系统解码器，为 APNG 接入 LINE 1.12.0 解码器。
播放／暂停使用图标，保留暂停意图及当前帧；GIF／WebP 继续播放时系统从头开始，APNG 继续当前位置，有限循环结束可再次播放。
宿主后台、隐藏或切换立即停止并解除旧 ImageView 绑定，关闭／换图释放 APNG native 帧资源。
仅当前 RESUMED 且可见宿主驱动动画；暂停或后台保留有界解码资源，恢复前台依据既有播放意图。
动画源画布限制 2048 边长／400 万像素，GIF／WebP 最多 1000 帧，APNG 最多 200 帧、预估及实际解码至多 64 MiB；超限／动画失败有静态回退提示。
保存与分享保留原始字节及 MIME，静态回退不会把导出变成首帧。

[实现] 保存通过 MediaStore 发布到 Pictures/ViriViri，写入期间 pending，失败或取消清理未完成项目。
分享通过 FileProvider 暴露单独共享缓存目录，临时只读 URI 授权与系统 chooser。
分享缓存最多 8 个文件 / 64 MiB，保留最近 24 小时文件供接收端读取，满时拒绝新增并提示。
无分享应用、保存失败、原图加载失败均给出提示；系统分享完成与否由接收应用决定。
当前版本 cbee21e2 已由用户明确反馈验收通过；Windows 构建通过与用户实机验收分别记录，未推断所有异常场景均逐项执行。

### 5.7.1 `videoSurfaceEntity` — 视频显示资源

[实现] `PlaybackStagePanelRenderer` 负责显示形状，Activity 的 `ensureProductionVideo` 管理解码输出；parent 为舞台根。
Visible 沿用既有播放画布。两场景使用 LineTest 供 SDK 光标命中，幕布点击由舞台几何判定。原生 clickButtons 为零。
相对深度为 scaled video base 减有效半径，平面仅 scaled base。
视频解码 `PanelSurface` 由 Activity 持有，播放器仅借用。尺寸、曲率和比例变更只替换显示对象，没有单独的开孔 sibling。
只有路由交接或结束播放宿主时才解除播放器绑定。Activity 阻断新帧后，由 `disposeProductionVideo` 按身份解绑，
注销并销毁形状和输出，再销毁动态视频 entity；注册 UI 沿用 SDK 清理。

### 5.8 `grab_bar_panel` — 抓手条

```text
grab_bar.xml（非交互、不可抓取，仅指示）
└── Row [ic_grab_move 图标 24dp] + "握住并拖动屏幕"
```

`workbenchRootEntity` 的 `IsdkBoxCollider` 覆盖整条抓取区域，`grab_bar_panel` 是视觉子节点。手柄扳机／握柄与手势捏合都经 `SpatialManipulationSystem` 提交幕布位置。手势模式启用只覆盖抓取条的 `IsdkGrabbable`。按住抓取期间，幕布的确认动作让位给已捕获的抓取。观影室在正常释放时保存高度。
驾驶舱抓持期间，由抓持手柄的摇杆前后调整世界 Z。松手保留位置，现有 Z 限位继续生效。
抓持期间以及松手后摇杆回中前，舞台暂停缩放、曲率和进度输入。

相关系统（都在 `onSceneReady()` 注册，位于 `grab_bar_panel` 之外）：

| 系统 | 职责 |
| --- | --- |
| `GrabBarHoverSystem` | 抓手条悬停高亮；仅播放中且 Workbench 收起时淡出 |
| `SpatialManipulationSystem` | 输入源、会话、轴过滤、范围和最终提交；控制器按最近命中及根 collider 获取，不改全局按钮状态 |
| `InputPanelDeformer` | 输入组外层行为；仅呼出、拖拽、释放时计算朝向、距离形态和碰撞范围；没有新增场景实体 |
| `persistWorkbenchHeightAfterManipulation` | 主幕布统一会话正常释放后持久化舞台世界高度（仅 Y） |
| `AnalogMediaStageTuningSystem` | 右摇杆：上/下缩放全部层，左/右弯曲**全部层共用的那一个曲率**（无目标层）；**双扳机（任意手）** = 舞台主操作。判定用几何 `StageRayTargeting`（取不到姿态时回退 `rightEntity`）；**workbench 可见时模拟量整体不生效**；`ViriViriTarget` 每秒一行诊断 |
| `StageRayTargeting` | 纯数学：控制器射线与舞台平面/矩形的求交，使输入不受曲率位移影响（有 JVM 单测） |
| `PlaybackStageGeometrySystem` | 请求主线程几何帧；控制器等视频对象与舞台 UI 就绪后提交最新整组布局 |
| `AnalogWorkbenchSummonSystem` | 驾驶舱正式版及观影室 DEBUG：A 调用与舞台点击相同的 `onStagePrimaryAction()`。在驾驶舱，`immersivePanelClickButtons` 将 A 留给工作台快捷键 |

> 契约文档中的 `grab-handle` 组件（`CinemaTheme` 的 `cinema-watch-controls` 画布成员）
> 位于 `TRANSPORT` 覆盖层内；当前实现把抓取能力放在
> 锚点实体上，`TRANSPORT` 内没有独立抓手控件。

### 5.9 2D 窗口

```text
PancakeActivity → PancakeScreen（MaterialTheme）
└── Column [背景 #102025, 20dp 内边距]
    ├── 浏览操作（推荐与搜索结果共用筛选行，其余浏览页面使用独立操作行）
    │   ├── 搜索视频（列表页）               openSearchWorkspace
    │   ├── 我的主页图标（无账号功能时为设置） openOwnProfile / openPlaybackSettings
    │   └── 头显图标                         交接视频输出 → 回沉浸式并移除 2D 任务
    └── Box(weight = 1)
        └── RecommendationContent(showPlayer = true)
            ├── destination = RECOMMENDATIONS → CenterContentWorkspace（同上 5.3）
            ├── profileOpen → UserProfileScreen（2D 左上返回、右侧切沉浸；覆盖来源页，保留列表位置与 Viewer 输出）
            ├── engagementOpen → EngagementScreen（评论覆盖原 UI，保留 Viewer 输出）
            ├── settingsOpen → PlaybackSettingsScreen（中心内容覆盖层）
            │   └── SettingsPage.LANGUAGE → LanguageSettings
            ├── guestProfileOpen → GuestProfileScreen（游客的「我的」）
            ├── accountOpen → AccountScreen（覆盖原 UI，保留 Viewer 输出）
            └── destination = VIEWER
                └── Viewer → PancakeViewer
                    ├── 详情标题栏 → 返回列表、推荐首页、视频标题、头显图标
                    ├── PlayerOutput → AspectRatioTextureView
                    ├── 居中播放控制、进度条、字幕和弹幕
                    ├── 漂浮菜单、空降和盯帧操作区
                    └── 详情模式 → UP 主行右端关注、互动；固定右栏 → 合集（播放模式＋列表）／评论（含楼中楼）／相关视频
```

原生 2D 作者资料展示公开身份、认证、等级、会员标识及可用的关注、粉丝、获赞、投稿数。打开登录账号本人的资料时，显示「我的主页」、历史与设置入口；硬币与经验取自当前账号。游客的「我的」也可以打开历史和设置。个人页历史图标旁的 `GuestModeProfileButton` 直接切换游客模式。设置以 `SettingsPage` 管理首页及外观、语言、音视频、关于二级页。账号管理复用既有账号覆盖层，返回时先回设置首页，再按当前会话回到个人资料或游客页。中心面板保持原父节点、锚点和相对深度；设置复用中心面板的显隐与命中通道，页内编辑交给输入控制器，设置页不持有视频 Surface。

[实现] `AppLanguageSettings` 使用 Android 的应用语言存储；默认简体中文，也可选英文。2D 和沉浸式宿主处理语言配置变化，不重建 Activity；沉浸式宿主同时刷新已加载的原生播放控件和拖动条文案。`AppAppearance` 独立保存当前深浅模式、预设选择和命名自定义方案。`AppearanceThemeLibrary` 分别恢复浅色、深色的选择，单项失效只回退该项。顶栏快捷切换恢复对应方案，2D、沉浸 Compose 及原生播放控件响应同一主题。预设名随语言变化，自定义名称和所选场景、主题不变。

[实现] 2D 标题栏左侧承载当前页面返回与标题，右侧承载历史、我的主页、模式切换等宿主入口。沉浸式由 `GlobalNavigation` 统一承载全局操作，返回当前视频在各中心页面的右上角。搜索、账号和作者资料的页内返回位于各自内容面板左上。两边的我的主页共用 `AccountAvatarButton`，登录头像加载后裁圆并绘制描边。

`FollowButton` 复用 `FollowController` 的账号、目标和会话版本状态。临时读取错误自动补读一次，状态未知或读取失败显示「重试关注状态」。关注写操作仍使用现有生命周期和身份准入。

原生 2D 的首页和本人主页可打开观看历史。本机记录跨宿主共享，未登录和隐身时也照常记录。B 站同一视频合并成一条，保留最后观看的分 P 与进度。仅在已登录且未隐身时读取云端页，仍按分 P 与本机比较，按时间排序并显示来源图标；本机记录不会同步到云端。历史条目按分 P 和进度续播，详情返回时恢复历史列表并进入小窗。

详情页的标题栏返回和系统返回均进入小窗浏览。全屏返回先回详情，展开的播放器面板先处理自己的返回。搜索页的内置键盘在有界高度内排布数字、字母和操作键。 原生 2D 列表通过放大镜进入搜索，搜索页和结果页均在左侧提供返回箭头。详情与全屏播放器在实际播放且连续 3 秒无操作后收起控制层；菜单、盯帧及拖动进度期间保持可见。拖动主进度条时按秒请求附近关键帧缩略图，松手后执行跳转；无法读取预览时仍显示目标时间。

2D 与沉浸式共享 `ViriViriUiState` 和 `PlayerSession`。2D 用 `attach2dSurface` 接入 TextureView 的 Surface，沉浸式接入 SDK 面板托管的 Surface。参数与状态见[切换契约](quest-runtime-notes.md#2d-与沉浸式切换契约)，设备验收见 [HOST-02](device-acceptance.md#host-02原生-2d-与沉浸式播放交接)。

`PancakeScreen` 持有小窗和恢复全屏的显示状态。小窗浮在浏览内容上，独立接管自身命中，浏览网格保持原布局。它和详情播放器通过同一个会话交接视频输出。播放区域内的浮层由 `PancakeViewer` 管理，菜单打开时不改变视频容器尺寸。中央播放／暂停与快进快退复用同一圆形视频蒙层，中央按钮尺寸更大。盯帧面板浮在视频下部，左侧选择步长与方向，右侧控制字幕、弹幕和截图。默认单帧，向前或向后定位到实际视频时间戳，并等待播放输出更新。暂停和面板显隐由 `PancakeViewer` 管理；`PlayerSession` 仍持有播放器和输出。

原生 2D 的首选系统窗口尺寸为 1280×800 dp，实际大小由 Horizon OS 分配。全屏覆盖整个应用内容区，左上角提供返回详情和主页，主页继续通过小窗显示当前播放。空降从整个 2D 内容区底部浮出，时／分／秒与进度条共享预览值，只有确认才提交。播放器常用动作使用带语义名称的图标，倍速与清晰度保留可读数值。

---

## 6. 术语总表

### 6.1 层级与宿主

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 沉浸式模式 / immersive mode | `SpatialVideoSampleActivity` | 实现 |
| 2D 窗口 / pancake | `PancakeActivity` / `PancakeScreen`（Compose；不使用旧 XML 布局） | 实现 |
| 工作台 / Workbench | `ImmersiveWorkbench*`，`spatial-workbench-*` 模块 | 实现 |
| 面板 / Panel | Meta Spatial SDK `Panel` + `PanelRegistration` | 实现 |
| 面板外壳 / Panel shell | `SpatialPanelShell` / `WorkbenchPanelShell` | 实现 |
| 轨道 / rail | 左右两条 45° 侧翼面板（Detail / Context） | 实现 |

- [实现] 场景、透视和两项亮度由 `ImmersiveEnvironmentUi` 表示，透视只改变背景呈现。
  `CockpitDockAction` 代表六个入口。播放列表和评论共享 `cockpit_right` 的一个显示位置。

### 6.2 空间与实体

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 工作台锚点 | `workbenchRootEntity`（`Entity.create`，运行时持有；`R.id.workbench_root` 已声明但未被引用） | 实现 |
| 媒体舞台 / MediaStage | `R.id.spatialized_video_panel` | 实现 |
| 视频表面 / video surface | `videoSurfaceEntity`（运行时轴载体；带 `Transform` 和 `Hittable`，两场景使用 `MeshCollision.LineTest`，指向反馈由 SDK 绘制，点击使用几何判定） | 实现 |
| 抓手条 / Grab bar | `R.id.grab_bar_panel` | 实现 |
| 独立输入台根 | 场景节点 `InputMethodAnchor` + `ImmersiveInputPanelHost` | [实现] 世界空间定位策略和显示；移动由 `SpatialManipulationSystem` 提交，外层 `InputPanelDeformer` 决定形态 |
| 输入台高度记忆 | `InputPanelPlacementSession` | [实现] 进程内仅保留手动高度，无完整姿态持久化 |
| 输入台距离曲线 | `InputPanelDistanceProfile` | [实现] 水平距离到倾角／尺寸倍率，抓取范围上限 0.75m |
| 输入台拖动／复位条 | `InputMethodGrabBar` + `R.id.input_method_grab_bar_panel` | [实现] 不属于舞台，无视频 Surface |
| 舞台压暗层 / Stage backdrop | `R.id.stage_backdrop_panel` + `StageBackdrop()` | 实现 |
| 弹幕层 | `R.id.danmaku_overlay_panel` + `DanmakuOverlay()` | 实现 |
| 外部收起命中层 | scene 节点 `WorkbenchOuterDismiss` | **已退役**：运行时设 `Visible(false)` 且不可命中（`hideOuterDismissHitLayer()`）；"点外部收起"改由虚空点击接管 |
| 中心面板 scene 节点 | scene 节点 `WorkbenchCenterContent` | 实现 |
| 手腕快捷面板 | `R.id.wrist_quick_controls_panel` + `WristAttached` + `WristQuickControls` | 实现（两种沉浸场景） |
| 自定义 ECS 组件 | `SpatializedAudioPanel` / `PanelLayerAlpha` / `WristAttached` | 实现 |

### 6.3 面板与槽位

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 槽位 / slot | `PanelSlot` | 实现（部分成员未接线） |
| 呈现策略 | `PanelPresentationPolicy` | 实现（**部分**：仅 `PERSISTENT` 被 `PlaybackCanvasReducer.visibleSlots()` 消费，见 `PlaybackCanvasContracts.kt:82-86`；`AUTO_FADE` / `ON_DEMAND` / `TRANSIENT` / `THEME_CONTROLLED` 无 reader） |
| 主题布局 | `ThemeLayout` / `SlotPlacement` | 契约 |
| 主题画布 | `WorkbenchCanvas`（core） | 契约 |
| 组件树 | `ComponentNode` / `ComponentKind` / `ComponentGroup` | 契约 |
| 系统工具模块 | `SystemToolbarModule` / `ToolbarModule` | 契约 |
| 画中画坞 / PiP dock | `PipDock` / `ContentExclusion` | 契约 |

> **已核实（2026-10-07）：上表中"主题布局 / 主题画布 / 组件树 / 系统工具模块 / PiP dock"五项
> 不仅未接线，而且各自的关键字段零消费。**
> 对 `app/src/main` 全仓搜索 `offsetMeters|placement(|SpatialAnchor|Meters3|ThemeLayout|sizeMeters`
> → **零匹配**。`SlotPlacement` 的 anchor / offset / rotation / size / shape / parent / depthRelation
> 没有任何 runtime reader；`SpatialTheme` 的唯一 runtime 消费者
> `ImmersivePlaybackCanvasHost` 只读 `presentationPolicies`，且只消费其中的 `PERSISTENT`。
> 真实布局在 app 模块的 `WorkbenchLayoutConfig`（Kotlin 常量），与主题契约**互不相通**。
> 详见 [immersive-theme-runtime-design.md](immersive-theme-runtime-design.md) §3.1。

`PanelSlot` 的实际接线情况：

```text
MEDIA_STAGE      <- stage_backdrop_panel（压暗层）
TRANSPORT        <- controls_id
SYSTEM_TOOLBAR   <- mr_panel（NAVIGATION）、PLAYBACK_CONFIG [未接线]
BROWSE           <- center_content_panel（列表 / 搜索）
CONTEXT          <- video_selector_panel（左）与 mode_panel（右）
ACTION_SHEET     <- input_method_panel（仅主题语义映射；显示由独立输入宿主管理）
FOCUS            [契约]
SHORTS_DETAILS   [契约]
SHORTS_COMMENTS  [契约]
```

### 6.4 画布与布局模式

| 术语 | 类型 | 状态 |
| --- | --- | --- |
| 交互画布 | `PlaybackCanvas`（`QUIET_WATCH` / `PLAYBACK` / `BROWSE` / `CONTEXT`） | 实现 |
| 画布状态 | `PlaybackCanvasState` + `PlaybackCanvasEvent` + `PlaybackCanvasReducer` | 实现 |
| 布局模式 | `ImmersiveLayoutMode`（`WATCH` / `FOCUS` / `EDIT` / `SHORTS`） | 契约 |
| 工作台呈现 | `WorkbenchPresentation`（`NORMAL` / `SHORTS`） | 实现（`SHORTS` 通路未实现） |
| 工作台内容 | `WorkbenchContent`（`NONE` / `WORKBENCH_EMPTY` / `BROWSE` / `VIDEO_CONTEXT` / `FOCUS`） | 实现 |
| 工作台模块 | `WorkbenchModule`（7 项） | 实现（`PLAYBACK_CONFIG` / `SHORTS_ACTIONS` 未接线） |
| 工作台事件 | `WorkbenchEvent`（8 项） | 实现 |
| 深度关系 | `SpatialDepthRelation`（`ROOT` / `FRONT_OF_PARENT` / `BEHIND_PARENT`） | 契约 |
| 溢出策略 | `CanvasOverflowPolicy`（`CLIP` / `VISIBLE`） | 契约 |

### 6.5 内容路由

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 中心工作区路由 | `SearchWorkspaceRoute` | 实现 |
| 右轨默认标签 | `ImmersiveRightPanel` / `tabSelection` / `VideoContextState.detailsLoaded` | [实现] 先按详情／相关能力准入，再按当前完整身份的成功详情判定；不支持的 tab 禁用，主动选择优先 |
| 内容平台与能力 | `VideoPlatform` / `PlatformDescriptor` / `PlatformCapabilities` / `PlatformContentSession` | [实现，app] 编译期适配、启动选择；UI 与命令共同准入，不是动态主题 renderer |
| 媒体／作者身份 | `MediaIdentity` / `CreatorIdentity` / `stableKey` | [实现，app] 平台命名空间与不透明视频／分集／作者 ID |
| 内容分页 | `VideoPageRequest` / `VideoPage` / `nextCursor` | [实现，app] 平台解释游标，通用状态不猜 B 站页码或以短页终止 |
| 播放请求身份 | `ContentPlaybackRequest` / `playbackGeneration` | [实现，app] 同身份重试、切清晰度与分集切换也产生新代次；旧回调拒绝 |
| 个人设置 | `PlaybackSettingsScreen` / `GuestProfileScreen` | [实现] 中心内容覆盖层，宿主承载返回和输入，沿用中心面板深度与锚点，无视频 Surface |
| 应用语言 | `SettingsPage.LANGUAGE` / `AppLanguageSettings` | [实现] 2D 与沉浸共用，独立于场景和外观 |
| 账号页选择 | `ViriViriUiState.accountOpen` / `AccountScreen` | [实现] 复用中心内容宿主 |
| 用户主页选择 | `profileOpen` / `UserProfileScreen` | [实现] 复用中心内容宿主，覆盖 UI 并保留视频输出 |
| 图片查看 | `ImageViewerController` / `ImageViewerPanel` / `ImageViewerLease` | [实现] 独立来源/请求/宿主租约，沉浸式独立 panel、2D 覆盖层，无视频输出 |
| 账号互动 | `EngagementEntry` / `EngagementMode` / `EngagementScreen` | [实现] 图标与选择区位于详情内；engagementOpen 只承载评论覆盖层，无视频输出 |
| 互动数据与请求 | `EngagementController` / `EngagementIdentity` / `EngagementView` / `BilibiliEngagementApi` | [实现] 账号/视频/宿主绑定、分页、显式写入及未确认结果 |
| 用户数据与投稿 | `UserProfileController` / `UserProfileState` / `CreatorProfileProvider` | [实现] 可选公开作者能力、CreatorIdentity、opaque cursor、取消失效与窗口位置 |
| 投稿播放返回 | `profilePlaybackReturn` / `profileReturnCreator` | [实现] 返回播放来源作者身份的缓存主页 |
| 头像加载 | `UserAvatar` / `AvatarImageLoader` | [实现] 有界缓存与可取消请求 |
| 登录状态与会话 | `BilibiliAccountController` / `AccountUiState` / `BilibiliSessionVault` | [实现，B 站 legacy] 仅选中且支持账号能力时创建；其他平台不读取其会话 |
| 返回目标 | `WorkbenchReturnTarget` | 实现 |
| 文本输入目标 | `InputMode` | 实现 |
| 观看目的地 | `ViriViriDestination` | 实现 |
| 浏览会话 | `ImmersiveBrowseSession` + `ImmersiveBrowseSessionReducer` | 实现 |
| 浏览来源 | `PlaybackBrowseOrigin` / `BrowseContinuation` / `BrowseOriginResolver` | 契约 |
| 虚拟消息 | `TransientMessage` / `TransientMessageState` / `TransientMessageSeverity` / `TransientMessageHost` | 实现 |

### 6.6 搜索与输入法

见 5.6 的输入法契约表。补充：

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 搜索工作区 | `SearchWorkspaceState` | 实现 |
| 离线输入引擎 | `WolvicInputEngine` / `PinyinCandidates` | [实现] |
| 生产候选合成 | `InputComposer` / `InputCandidate` / `CompositionRange` | [实现] |
| 中文词库排序上下文 | `InputPurpose` | [实现] 搜索与普通文本分别缓存 |
| 旧搜索合成辅助 | `SearchComposition` | [契约] core 独立辅助函数，未接管运行时编辑 |
| 搜索筛选 | `VideoListFilterState` / `VideoListSort` / `VideoListDateFilter` / `VideoListDurationFilter` | 实现 |

### 6.7 播放控制

| 术语 | 代码 | 取值 |
| --- | --- | --- |
| 清晰度 | `PlaybackQuality` | `AUTO` / `360p` / `480p` / `720p` / `1080p` |
| 显示比例 | `PlaybackDisplayRatio` | 自动（英文 Auto）/ `16:9` / `4:3` / `1:1` / `9:16` |
| 画布大小 | `PlaybackCanvasSize` | `紧凑 0.82` / `标准 1.00` / `宽大 1.18`（钳制 0.70–2.00） |
| 倍速 | `PlaybackSpeedControl` | [实现] 日常菜单为 0.75 / 1 / 1.25 / 1.5 / 2 / 2.5 / 3x，由 `player.playbackParameters.speed` 驱动 |
| 音量 | `PlaybackVolumeControl` | 由 `player.volume` 驱动 |
| 沉浸式播放工具 | `ImmersiveTool` | [实现] 预览与菜单保留播放控制；空降只隔离播放控制；盯帧（含暂隐）在双场景隔离所有其他面板 |
| 舞台曲率 | `PlaybackStageCurvature`（`Flat` / `Cylinder`） | 半径 1.5–8 m（`MIN_RADIUS_METERS` / `MAX_RADIUS_METERS`），`Flat` 等价无限半径 |
| 曲率编辑器 | `AnalogMediaStageTuningSystem` | 右摇杆更新 `ViriViriUiState.playbackCurvature`，宿主通过 `applyPlaybackStageParameters` 把完整参数提交给 `PlaybackStageController`；`PlaybackStageGeometrySystem` 请求同一几何批次，由 `PlaybackStagePanelRenderer` 提交。视频/开孔保持同一最终范围、完整帧 UV 和绝对半径补偿；弹幕和压暗层为完整 viewport。持久化键不变 |
| 媒体状态 | `ImmersiveMediaStatus` / `immersiveMediaStatus()` | 标题 + 副标题 |
| 播放呈现契约 | `StageInput` / `StageLayout` / `StageCoordinator` / `StageRenderer` | [契约，playback-stage-core] 参数与资源提交协调；未接管实际画面，见 4.4 |

### 6.8 视觉与主题

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 调色板 | `CinemaPalette`（`DARK` / `LIGHT` / `HIGH_CONTRAST`） | 实现 |
| 颜色角色 | `CinemaColorRole`（13 项） | 实现 |
| 交互态颜色 | `InteractionColors`（hover / pressed / focus / disabled） | 契约 |
| 面板样式 | `WorkbenchPanelStyle` / `DefaultWorkbenchPanelStyle` | 实现 |
| 输入台皮肤 | `InputConsoleStyle` / `InputConsoleSkin` | 实现 |
| 主题 | `SpatialTheme` + `CinemaTheme.create()` | 契约（Cinema fixture） |
| 主题校验 | `ThemeValidator` / `MediaOverlayValidator` | 契约 |
| 内容可访问标记 | `ContentAccess`（`STANDARD` / `CHARGING_EXCLUSIVE`） + `ContentAccessBadge` | 实现 |
| 缩略图容器 | `MediaThumbnailFrame` | 实现 |

### 6.9 弹幕

| 术语 | 代码 | 状态 |
| --- | --- | --- |
| 弹幕事件 | `DanmakuEvent` | 实现 |
| 弹幕泳道族 | `DanmakuLaneFamily`（`SCROLLING` / `TOP_FIXED` / `BOTTOM_FIXED`） | 实现 |
| 泳道预计算辅助 | `DanmakuLaneAssignment` / `prepareDanmaku()` / `scheduleDanmakuLanes()`（[源码](../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLaneScheduler.kt)） | **[未接线]** 仅保留辅助源码／测试，不是生产 streaming 入口 |
| 弹幕运行时 | `DanmakuCanvasRuntime` / `DanmakuStreamSource` / `ActiveDanmaku`（[源码](../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRuntime.kt)） | [实现] 单请求共享窗口／测量缓存，各 Canvas 独立占用记录、时钟与 seek 重建 |
| 弹幕输出组分发 | `DanmakuGroupDispatcher`（[源码](../app/src/main/java/com/m0e_n00b/viriviri/DanmakuGroupDispatcher.kt)） | [实现，app] 现有模式下单次分组和轨道准入；主题组仍是独立契约。见[组件手册](components/app.md#72-实际弹幕路径与遗留辅助逻辑) |
| 渲染度量 | `DanmakuRenderMetrics` / `DanmakuRenderConfig` | 实现 |
| 平台窗口数据源 | `DanmakuDataSource` / `windowDurationMs` / `loadWindow` / `EmptyDanmakuDataSource`（[源码](../app/src/main/java/com/m0e_n00b/viriviri/DanmakuSource.kt)） | [实现，app] 单媒体身份、毫秒半开窗口；失败抛出，空列表只表示成功空窗 |
| B 站生产协议解析 | `buildBilibiliDanmakuEvent()` / `BilibiliDanmakuProto.parseStrict()` | [实现，B 站适配器] 生产窗口使用严格 protobuf；CID／分片换算不进入通用 runtime，Fake 不调用此路径 |
| B 站旧全量 XML 解析 | `parseBilibiliDanmakuXml()` | [未接线] 保留旧全量加载辅助源码与测试；不是当前 streaming 窗口入口 |
| 弹幕模式 | `DanmakuMode`（`OFF` / `FLAT` / `SPATIAL`） | 契约 |

---

## 7. 命名不一致与遗留项

[实现] 评论原有“展开图片”已替换为点击缩略图打开独立原图查看器（见 5.7.0）；不再在评论行内扩展图片。原图与动图版本 cbee21e2 已收到用户验收通过反馈。

[实现] 左栏点赞、投币、收藏和固定评论入口已由 `EngagementEntry` / `EngagementScreen` 接线；原不可用评论覆盖层已删除。

[实现] 原左栏作者入口的禁用占位已由 `CreatorProfileEntry` 接线；本人主页的设置承载账号管理入口。
资料不全时仅隐藏缺失字段；不能把昵称、默认数值或未认证状态解释为已验证身份。

以下问题**只在本文记录，本次不改动**：改名前需先确认场景授权与主题契约。

1. **三套「画布」概念同名不同层**
   `WorkbenchCanvas`（core，主题画布配方）、`PlaybackCanvas`（core，运行时交互焦点）、
   `WorkbenchContent`（app，中心内容路径）语义相近但互不继承，容易误读。
2. **`PanelSlot` 成员与实体并非一一对应**
   `CONTEXT` 同时被左 Detail rail 与右 Context rail 复用；`BROWSE` 实际承载
   中心列表/搜索（而非左侧浏览）；`ACTION_SHEET` 仍有输入台主题语义，
   但输入台运行时显示及姿态由独立宿主管理，不消费该槽位的舞台显示控制。
3. **左右 rail 高度常量与实参不一致**
   `WorkbenchLayoutConfig` 有 `rightRailHeight = 0.58f`，但 `modePanelRegistration()`
   使用 `layout.leftRailHeight`（0.90 m）。该常量当前未被消费。
4. **`NORMAL` 恒显双 rail 与 `PlaybackCanvas` 配方冲突**
   `ImmersiveWorkbenchReducer.modules()` 在 `NORMAL` 下无条件加入 `DETAIL_RAIL` 与
   `VIDEO_CONTEXT`，而 `PlaybackCanvasReducer` 的 `QUIET_WATCH`/`PLAYBACK` 并不请求
   `CONTEXT`。两套可见性来源并存，最终可见性由 app 层 reducer 决定。
5. **未接线的 runtime 名称**
   `WorkbenchModule.PLAYBACK_CONFIG`、`WorkbenchModule.SHORTS_ACTIONS`、
   `WorkbenchPresentation.SHORTS`、`WorkbenchContent.FOCUS` 均无对应实体或行为。
6. **未使用的资源**
   `res/layout/window_2d.xml`、`res/layout/debug.xml`、`res/values/ids.xml` 中的
   `debug_panel` 与 `workbench_root` 均无引用。2D 窗口已改为 Compose；
   `mode_panel.xml` 也已无运行时注册，右 rail 改为 Compose，舞台调试动作需要显式开启。
   锚点实体只由 `workbenchRootEntity` 持有。
7. **`PanelSlot.FOCUS` / `PanelSlot.SHORTS_DETAILS` / `PanelSlot.SHORTS_COMMENTS`**
   仅被 `CinemaTheme.create()` 的 fixture 引用，未映射到任何实体。
8. **`ImmersiveLayoutMode` 与 `WorkbenchPresentation` 描述同一维度**
   `WATCH`/`SHORTS` 与 `NORMAL`/`SHORTS` 重复表达了「横版 / 竖版」，且
   `ImmersiveLayoutMode` 多了 `FOCUS`/`EDIT`。
9. **播放呈现新契约与现有渲染并存**
   `StageCoordinator` 属于新纯 Kotlin 模块，尚未进入 runtime；`PlaybackStageController`
   仍驱动当前画面。不得把前者的测试通过描述为后者的曲率、开孔或缩放已修复。

---

## 8. 维护约定

1. **改结构先改授权**：新增固定空间面板必须在 Meta Spatial Editor 场景中授权；
   不得用 Kotlin `Entity.create()` 硬编码固定布局。
2. **一次交互只有一个所有者**：panel 回调、外部收起几何、hover/touch 兜底不得
   各自独立执行同一次显示/隐藏转换。
3. **隐藏必须同时关闭命中**：只用 `Visible` + 命中控制，不能用 Compose alpha 代替
   Spatial 面板隐藏。
4. **本文与源码同步**：修改 `PanelSlot`、`WorkbenchModule`、面板注册表、实体树或
   路由枚举时，同步更新本文第 3、4、6 节。
5. **结构变更后验证**：

   ```powershell
   .\scripts\build-windows-debug.ps1
   ```

   纯契约/reducer 变更可先用 `:spatial-workbench-core:test` 与
   `:spatial-workbench-compose:testDebugUnitTest`。
