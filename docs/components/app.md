# 应用、宿主与运行时组件手册

核对日期：2026-10-29。本文描述当前工作区源码，包含尚未提交的输入台改动；不把设计目标、目录登记或测试源码存在当成运行时能力。

[统一组件目录](README.md) · [共享 UI](shared-ui.md) · [核心契约](core.md) · [应用模块入口](../../app/README.md)

## 1. 组件边界与接入路径

```text
ViriViriApplication -> ViriViriAppState -> PlayerSession（一个播放器、一个活动输出）
                     |-> 业务 Controller / Bilibili provider / 图片与输入服务
                     |-> PancakeActivity -> 共享 Compose + 2D 输出
                     `-> SpatialVideoSampleActivity
                         |-> 面板注册 / ECS / 舞台渲染
                         |-> MoviePanel / MRPanel 内容宿主
                         `-> Host / System -> 状态、显隐、输入、几何提交
```

可复用 UI 接收状态及回调；平台行为仍由 app 层拥有。`ViriViriAppState` 当前直接依赖具体 `BilibiliPlaybackProvider`，不是已完成的多平台 provider 插件框架。下列组件通常是 app 内部实现，不承诺外部稳定 API。

### 1.1 受控目录不等于运行时工厂

[AppComponentCatalogue](../../app/src/main/java/com/m0e_n00b/viriviri/AppComponentCatalogue.kt) 的 `descriptors()` 合并库侧与宿主侧描述；`registry()` 返回 core 查询表，`referencedComponentIds()` 收集主题树、组件组及面板内容 ID。它们供目录对账及校验使用，当前 app 没有按描述字符串自动实例化 Compose 组件的运行时 renderer。

新增目录条目前，先确认实现归属，再提供唯一 ID、种类、允许槽位、兼容面板类及实现引用。目录条目应由拥有实现的模块声明。描述字符串是定位元数据，不是反射调用指令；新增条目并不会注册面板或使 UI 出现。对账依据为 [AppComponentCatalogueTest](../../app/src/test/java/com/m0e_n00b/viriviri/AppComponentCatalogueTest.kt)。

全部 10 个宿主条目如下；本表不将占位条目算作可用实现。

| ID | 状态 | 当前内容／实现 | 槽位 |
| --- | --- | --- | --- |
| `mediaStage` | 实现 | 直接管理的视频面板资源 | `MEDIA_STAGE` |
| `transport` | 实现 | `controls_id`／Android View 控制布局 | `TRANSPORT` |
| `centerContent` | 实现 | `ImmersiveCenterContentPanel` | `BROWSE` |
| `detailRail` | 实现 | `ImmersiveLeftPanel`，由 `MoviePanel` 承载 | `CONTEXT` |
| `contextRail` | 实现，目录元数据过时 | `ImmersiveRightPanel`，实际为 Compose 注册 | `CONTEXT` |
| `systemToolbar` | 实现 | `GlobalNavigation`，由 `MRPanel` 承载 | `SYSTEM_TOOLBAR` |
| `inputConsole` | 实现 | `ImmersiveInputMethodPanel` | `ACTION_SHEET` |
| `focusPanel` | 未接线 | 目录写明未实现，没有对应实体 | `FOCUS` |
| `shortsDetailsRail` | 未接线 | 目录写明未实现，没有对应实体 | `SHORTS_DETAILS` |
| `shortsCommentsRail` | 未接线 | 目录写明未实现，没有对应实体 | `SHORTS_COMMENTS` |

`contextRail.implementationRef` 仍指向 `R.layout.mode_panel`，实际内容以 Activity 的 `modePanelRegistration()` 为准。本次仅修正文档并记录差异，不修改 Kotlin 目录。18 个未注册主题语义 ID 见统一目录；不能把它们与已有不同名称的功能直接画等号。

## 2. 面板接入与空间所有权

[SpatialVideoSampleActivity](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt) 的 `registerPanels()` 包含 11 项常规注册及 DEBUG 下 1 项手腕注册。视频 `PanelSceneObject` 直接登记到场景对象系统，不在这 12 个面板注册中。

| 面板资源 | 内容／所有者 | 父级／锚点、输入与显隐 | 视频 Surface |
| --- | --- | --- | --- |
| `controls_id` | Activity／Transport View | 舞台下；Workbench 模块控制；控件负责操作回调 | 无 |
| `video_selector_panel` | `MoviePanel`／`ImmersiveLeftPanel` | 舞台左 rail；Workbench 控制；业务 UI 接收输入 | 无 |
| `mode_panel` | `ImmersiveRightPanel` | 舞台右 rail；Workbench 控制；Compose 处理 tab／行操作 | 无 |
| `mr_panel` | `MRPanel`／`GlobalNavigation` | 舞台上方；Workbench 控制；导航回调 | 无 |
| `center_content_panel` | `ImmersiveCenterContentPanel` | 场景授权中心面板，运行时接入舞台；中心路由单独控制 | 无 |
| `image_viewer_panel` | `ImageViewerController`／`ImageViewerPanel` | 左 rail 下的独立查看器；查看器状态及回调控制 | 无 |
| `input_method_panel` | `ImmersiveInputPanelHost`／`ImmersiveInputMethodPanel` | 独立 `InputMethodAnchor` 下；输入宿主代次控制显示及准入 | 无 |
| `input_method_grab_bar_panel` | `ImmersiveInputPanelHost`／`ImmersiveInputGrabBar` | 同一输入台根；左圆抓取、右圆复位；操作管线提交 | 无 |
| `stage_backdrop_panel` | `StageBackdrop`／舞台宿主 | 舞台下；压暗层，不承担碰撞命中 | 无 |
| `danmaku_overlay_panel` | `DanmakuOverlay`／舞台宿主 | 舞台下；覆盖层，不承担碰撞命中 | 无 |
| `grab_bar_panel` | Activity／`GrabBarHoverSystem` | Workbench 根下的视觉抓手；命中由根的碰撞体和操作绑定拥有 | 无 |
| `wrist_debug_panel` | Activity／`WristAttachedSystem` | DEBUG 左手；系统按姿态控制显示 | 无 |

相对深度由[当前实体树与坐标表](../ui-structure-and-terminology.md#2-spatial-实体树沉浸式模式)和[空间坐标](../spatial-coordinates.md)记录。舞台视频、压暗、弹幕分别由 `PlaybackStageLayer` 表达，默认局部 Z 为 `0`、`+0.01`、`-0.01` 米，实际应用还受缩放及曲率推导影响；图片查看器在左 rail 前方 8 cm。输入台独立定位，不继承舞台深度。不要在业务 Composable 中复制空间坐标。

`SpatialPanelVisibilityController.setVisible(slot, entity, visible)` 按实体取消旧动画，默认 200 ms／4 步更新 `PanelLayerAlpha`，隐藏末尾设置 `Visible(false)` 以移除命中；显示前先设置可见。`clear()` 取消待执行回调，不能把它理解为自动隐藏所有实体。一个交互只经由一个宿主执行显隐状态转换。

## 3. 会话、状态与宿主适配

| 组件 | 输入与输出 | 生命周期／错误边界 |
| --- | --- | --- |
| `ViriViriApplication`／`ViriViriAppState` | 应用级产品状态及操作；推荐、搜索、账号、播放器参数 | 宿主读取同一实例；切换窗口不另建产品会话 |
| `PlayerSession` | `setMediaSource`、`setMediaItem`；2D／沉浸式 Surface 接入 | 拒绝无效 Surface；同对象普通重复 attach 不重复绑定；按身份 detach，旧回调不清除新输出 |
| `ImmersiveMediaStageHost` | 语义目标 `immersive-video`、时钟、seek；将 core effect 转给宿主 | `attachOutputAfterHandoff` 显式重绑保留输出；`close()` 只丢弃宿主引用，不释放 SDK Surface |
| `ImmersivePlaybackCanvasHost` | core 的画布事件与语义槽位集合 | 不代表主题几何已执行；下一步仍由 Workbench 宿主转换 |
| `ImmersiveWorkbenchHost`／`ImmersiveWorkbenchReducer` | `dispatch(WorkbenchEvent)`／可见模块集合 | 模块不变时不重复应用；`applyCanvasSlots` 会折叠为一个产品事件，不是完整槽位直通 |
| `ImmersiveBrowseSessionReducer` | 打开、取消、目的地变化；是否返回播放 | 在浏览上方进入搜索不等于选择视频；真实目的地转换才触发相应返回 |
| `ImmersivePlaybackControlState`／`SeekDragPlaybackPolicy` | 播放意图与实际播放分开；保存拖动前意图 | 暂停图标按 `playWhenReady`，不是用缓冲时的 `isPlaying` 反推；拖动结束只恢复保存的意图 |
| 时间轴、覆盖策略、媒体状态、重试策略 | `ImmersiveTransportTimeline`、`ImmersiveTransportOverlayPolicy`、`immersiveMediaStatus`、`canRetryImmersiveMedia` | 重试仅在观看目的地、有选择、有错误且未解析时可用 |

Surface 交接的实际入口示意，参数须来自当前宿主拥有的资源：

```kotlin
// 同一应用级 PlayerSession；宿主退出该输出时使用原对象 detach。
appState.playerSession.beginOutputHandoff()
appState.playerSession.attach2dSurface(surface)
// ...该 surface 的宿主被销毁...
appState.playerSession.detachSurface(surface)
```

`beginOutputHandoff()` 清理活动绑定，不主动 seek；`reattachImmersiveSurface()` 用于明确的路由交接。窗口生命周期不拥有播放器销毁权限。详见 [Media3 交接规范](../../.trellis/spec/frontend/media3-surface-handoff.md)。

## 4. 推荐、搜索、筛选与业务 UI

| 组件组 | 接入责任 | 说明入口 |
| --- | --- | --- |
| `RecommendationContent`／`RecommendationPanel`／`VideoListPanel` | 从应用状态渲染列表、观看及搜索；回调进入现有状态操作 | [推荐播放规范](../../.trellis/spec/frontend/bilibili-recommendation-playback.md) |
| `RecommendationPagination.kt`（`mergeRecommendationPage`） | 合并分页、去重与翻页状态的纯辅助逻辑 | [源码](../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationPagination.kt)及对应测试 |
| `VideoListFilterState`／`VideoListFilterBar` | 状态与可视筛选入口分离；本地推荐过滤和远端搜索参数映射不同 | 本节下表 |
| `BilibiliPlaybackProvider`／`BilibiliWbi` | HTTP、协议 DTO、签名、详情和播放源解析 | [推荐播放规范](../../.trellis/spec/frontend/bilibili-recommendation-playback.md) |
| `VideoContextState`／`VideoContextDetails`／`ImmersiveRightPanel` | 选集、合集、相关视频；详情／相关独立加载与错误 | [右侧上下文 rail](../right-context-rail.md) |
| `VideoMetadata`／`VideoDescription` | 当前视频的元数据和说明；无网络 owner | [UI 内容结构](../ui-structure-and-terminology.md#5-面板内容结构) |
| `BilibiliAccountController`／登录 API、WebView、协议、Cookie／Vault、`AccountScreen` | 登录流程、风险验证、身份和凭据生命周期 | [登录说明](../bilibili-login.md)、[登录规范](../../.trellis/spec/frontend/bilibili-login.md) |
| `UserProfileController`／`UserProfileScreen`／作者入口／头像 | 稳定 UID、主页、投稿、返回来源 | [主页头像规范](../../.trellis/spec/frontend/user-profile-avatar.md) |
| `FollowController`／`FollowButton` | 关注请求、会话有效性及忙碌／失败状态 | 同上 |
| `EngagementController`／API／Entry／Screen／`CommentVotes` | 点赞、投币、收藏、评论及投票；捕获账号和视频身份 | [互动规范](../../.trellis/spec/frontend/account-engagement.md) |
| `ImageViewerController`／Panel／`ViewerAnimation`／导出 | 原图、动图、保存、分享及资源释放 | [图片查看器规范](../../.trellis/spec/frontend/image-viewer.md) |
| `HostBackHandler`／`PanelIconButton` | 宿主返回与图标语义，复用现有窗口／焦点边界 | 图标固定 48 dp，tooltip 不获取焦点；`busy` 展示提交状态，业务层决定禁用 |

`BilibiliPlaybackProvider.sessionCookieHeader` 由账号 owner 提供，媒体／CDN 数据源不应继承账号凭据。互动遇到结果未知不能自动重复写入，失败与未知状态必须按专题规范区分。

### 4.1 筛选语义

源码：[VideoListFilter.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilter.kt)、[VideoListFilterBar.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilterBar.kt)。

| 输入 | 本地推荐列表 | 远端搜索映射 |
| --- | --- | --- |
| `COMPREHENSIVE`／`LATEST`／`DANMAKU`／`FAVORITES` | 保持输入顺序／按发布时间、弹幕数、收藏数降序 | `totalrank`／`pubdate`／`dm`／`stow` |
| 日期 `ANY`／`TODAY`／`THIS_WEEK`／`THIS_MONTH` | 不限／过去 24 小时、7 天、30 天的滚动窗口 | 不限传 null，其余使用枚举序号 |
| 时长 `ANY`／`SHORT`／`MEDIUM`／`LONG` | 不限／小于 10 分钟／10 至不足 30 分钟／至少 30 分钟 | 不限传 null，其余使用枚举序号 |

“今天”当前不是本地日历零点起算。未知发布时间在指定日期时不入选；未知时长在限定时长时不入选；缺失排序值使用最小值置后。筛选不会补取缺失元数据。

```kotlin
val filter = VideoListFilterState(sort = VideoListSort.LATEST)
val visible = filter.filterRecommendations(recommendations, nowEpochSeconds)
val searchOptions = filter.toBilibiliSearchOptions()
```

### 4.2 富文本与评论解析

[VideoRichContent](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichContent.kt) 只解析数据，不创建网络请求或播放器。`parseCommentEmotes` 最多检查 48 个 token，丢弃空／过长 token 和无效 URL；`parseCommentPictures` 最多处理前 9 张图片，只保留可归一化 URL，尺寸仅接纳 1..100000 的值，否则留空。

`videoTimeLinks(text)` 返回字符范围与秒数，最多 200 项；拒绝 URL 片段、非法秒数及三段格式中非法分钟。UI 使用 [VideoRichText](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichText.kt)／`CommentBody` 展示；时间链接点击仍通过应用的当前视频／分 P 身份准入，不能直接对任意已切换的视频 seek。图片点击交给独立查看器，不在评论行内创建第二套查看宿主。

## 5. 图片缓存与持久化

### 5.1 缩略图与头像

[ThumbnailRepository](../../app/src/main/java/com/m0e_n00b/viriviri/ThumbnailRepository.kt) 接收 URL，提供 `state`、`markLoading`、`download`、`store`、`abandon`；`download` 是阻塞工作，调用方安排线程与并发。默认已完成结果 LRU 为 80 项，正在执行的集合独立保存，避免 LRU 淘汰造成重复下载。状态为 `Loading`／`Ready`／`Failed`；失败只有 `retryFailed=true` 时重新准入。

归一化接受 HTTP／HTTPS，并将协议相对 URL 和 HTTP 转为 HTTPS。一次响应最多 8 MiB，以同一字节数组检查尺寸并采样解码到不超过 480×270；网络／解码异常返回 null，由 `store` 转成失败。缓存命中仍需由调用方发布到 UI 状态，不能只阻止请求而遗漏展示。

[AvatarImageLoader](../../app/src/main/java/com/m0e_n00b/viriviri/AvatarImageLoader.kt) 使用 24 项缓存和最多 4 个下载许可。`acquire(rawUrl)` 返回释放闭包，页面进入时获取、离开时调用；同 URL 在途请求引用计数共享，最后一个引用离开取消任务。`retry` 清理失败并发布 Loading；随后仍需进入 `acquire` 请求流程，不是独立启动下载的 API。

### 5.2 偏好设置

[AppPreferences](../../app/src/main/java/com/m0e_n00b/viriviri/AppPreferences.kt) 仅存非敏感设置，账号凭据属于独立 Vault。`SharedPreferencesAppPreferences` 使用 `viriviri_app_preferences` 文件。

| key | 当前行为 |
| --- | --- |
| `search_history` | 读写；trim、去空、去重，以 URL-safe Base64 编码各项；损坏项解码时跳过 |
| `playback_stage_scale` | 读写；经 `PlaybackCanvasSize.clampStageScale` 限制，缺失回退标准尺寸 |
| `playback_stage_curvature` | 统一曲率读写；优先读取此 key |
| `workbench_stage_y` | 舞台世界 Y 读写；有效范围 0.6..3.0 米，缺失／格式错误返回 null，清除后使用场景默认 |
| `playback_video_curvature`／`playback_danmaku_curvature`／`playback_backdrop_curvature` | 兼容旧版的三个只读 key；统一曲率 key 不存在时按顺序回退，当前保存不再写它们 |

输入台的手动高度是进程内会话，不写到这些 key。偏好模块不保存完整世界姿态、观看进度或第二份文本草稿。`save...` 使用 SharedPreferences 的 `apply()`，不能将方法返回当成同步落盘确认。

## 6. 输入组件生命周期

`AppInputField` 是唯一编辑文档 owner：调用方保存 `TextFieldValue`，`AppInputController` 只保留生命周期绑定的 `InputConnection` 和转换会话，`AppInputConsole` 渲染候选及按键。

```kotlin
val handle = remember { InputFieldHandle() }
var draft by remember { mutableStateOf(TextFieldValue()) }
AppInputField(
    id = "example-comment",
    value = draft,
    onValueChange = { draft = it },
    controller = appState.inputController,
    options = InputFieldOptions(InputFieldKind.TEXT, singleLine = false),
    handle = handle,
    readoutLabel = "评论",
)
// 可在非抢焦点的按钮回调中调用 handle.system()、handle.dismiss()。
```

以上示例在 app 内 Composable 中使用，需导入 Compose runtime 与 `TextFieldValue`。多行 Enter 不替代显式提交按钮。字段 ID／options 在一次挂载期应稳定；`admitted` 随当前窗口、路由及账号检查权限。控制器命令还校验 binding、epoch／generation 和渲染时捕获的宿主准入，陈旧回调不能编辑新字段。

密码不进入 readout、历史或预测；`readoutLabel` 仅使 TEXT 字段产生只读投影，最长 1000 个 UTF-16 单元且保持代理对边界，label 最长 80。隐藏、断开、释放和系统输入切换清理投影；它不是第二个可编辑字段。

引擎 SQLite／JNI 操作在单一工作线程，编辑回到 UI 线程，`close()` 在控制器生命周期结束时清理。空间呼出、拖动、复位、代次、距离曲线及隐身后的命中撤销见[空间操作组件说明书](../spatial-interaction-components.md)；2D 宿主继续内联同一控制台。语音槽保持禁用，没有 ASR 接入。

## 7. 舞台与弹幕

### 7.1 生产舞台

生产路径由 `PlaybackStageController` 归一化参数、推导完整 `PlaybackStageLayout`，由 `PlaybackStageGeometrySystem` 帧回调提交，`PlaybackStagePanelRenderer` 执行平台渲染。参数修改不直接执行原生几何操作；角色资源不齐时不确认 revision，部分提交失败时 `appliedLayout` 为空，不能把期望布局当命中目标。销毁后 controller 忽略后续提交。

`PlaybackStageGeometry`、`PlaybackStageCurvature`、`SpatialVideoContentQuad`、`PlaybackCanvasSize`、`PlaybackDisplayRatio` 共同计算比例、尺寸和曲率；`PlaybackQuality`／`playbackResolutionError`、倍速和音量辅助处理产品控制。详见[生产渲染](../production-stage-rendering.md)、[几何规范](../../.trellis/spec/frontend/playback-stage-geometry.md)。独立 `playback-stage-core` 的 `StageCoordinator` 目前不是生产替代路径。

### 7.2 实际弹幕路径与遗留辅助逻辑

当前路径为：应用为当前播放选择创建并重用一个 `DanmakuStreamSource`，创建时捕获视频 ID 与可用的 cid，播放解析新选择时重置该引用 → 延迟读取六分钟 protobuf 分段并缓存测量 → `DanmakuOverlay` 每个 Canvas 的 `DanmakuCanvasRuntime` 管理活跃项、车道与播放时钟。这不是按任意视频 ID 查询的多视频缓存；已有引用会直接返回。`ensureSegmentLoaded(progressMs)` 去重在途分段，并在边界前预取；后台 executor 不在绘制线程执行网络。跳跃超过阈值时 runtime 重建活跃集合。

`DanmakuRenderConfig`、`DanmakuRenderMetrics` 和 `danmakuBaseline` 共享字号、轮廓及基线几何，不能只改绘制字号不改测量。当前压暗与弹幕是非视频覆盖层，不拥有额外视频 Surface。多 surface 的 core 分配契约存在，不等于当前主题能动态增减弹幕实体。

`DanmakuLaneScheduler.prepareDanmaku` → `mergeDanmakuEvents`／`scheduleDanmakuLanes` 仍有源码及测试；它们由私有 `ViriViriAppState.loadDanmaku` 引用，但该旧加载入口无生产调用者。当前运行时使用 streaming 路径，不能按旧调度器文档推断实际车道占用。

## 8. ECS 与系统完整清单

数据 schema 的三个组件 `SpatializedAudioPanel`、`PanelLayerAlpha`、`WristAttached` 已有[字段与消费者说明](../../app/src/main/components/README.md)；生成代码不直接编辑。以下均为 app 侧现有类，不代表新增 SDK 能力。

| System／控制器 | 当前接入 | 使用与生命周期约束 |
| --- | --- | --- |
| `SpatialAudioSystem` | `onSceneReady` 注册 | 读取头部及带音频标记的面板 Transform，写同一声道混合器；实现假定能查询到 head，不提供缺失 head 的静默回退 |
| `PanelLayerAlphaSystem` | 注册 | 消费变更的 alpha 并限制到 0..1，作用于现有面板层；不是显隐状态 owner |
| `WristAttachedSystem` | 注册 | 只追踪本地带组件且有 Transform 的实体；头／手缺失时隐藏，删除时移出缓存 |
| `ImmersiveInputPanelHost` | 注册为系统 | 输入台的打开、可见、前景宿主准入；不拥有编辑文档 |
| `SpatialManipulationSystem` | 注册 | 操作会话、轴约束、形变验证与唯一姿态提交；占用控制器不再触发舞台操作 |
| `PointerInfoSystem` | 注册，依赖操作系统后执行 | 提供左右最近命中实体和世界射线快照；不切换 UI、不拥有抓取 |
| `GrabBarHoverSystem` | 注册 | 读取指针与播放／Workbench 状态决定视觉抓手透明度和高亮 |
| `AnalogMediaStageTuningSystem` | 注册 | 舞台射线、摇杆缩放／曲率、主操作与外部点击；通过回调进入宿主，按控制器消费状态过滤 |
| `AnalogWorkbenchSummonSystem` | 仅 DEBUG 注册 | 工作台恢复入口；产品状态仍经已有宿主处理 |
| `PlaybackStageGeometrySystem` | 注册 | 帧执行调用统一几何提交入口，无独立参数状态 |
| `SpatialPanelVisibilityController` | 普通控制器 | 显隐动画；不属于 `SystemBase`，退出时 `clear()` 取消 Handler 回调 |
| `GrabPilotSystem` | 遗留、未注册 | handle 到 followers 的旧通用镜像算法仍保留；当前操作链由 `SpatialManipulationSystem` 承担，不能将此类描述为正在驱动抓取 |

### 8.1 指针接口的实际边界

`PointerInfoSystem` 的 `leftEntity`／`rightEntity`、`leftRayOrigin`／`leftRayTarget`、右手对应字段为最近写入的快照。活跃本地控制器更新长度 5 米的射线；`nearestRayDistanceTo(point)` 对两侧已有快照取最近距离。`rayDistanceToPoint` 对零长段、起点后方返回 null，对超过端点的投影钳到端点。

**当前实现遇到控制器不活跃或查询为空时不会清空上一帧字段。** 因而非 null 不能证明该控制器此刻有效。消费方仍须按自身有效性、模式及准入条件判定，不能用缓存的命中快照单独启动新操作。本次记录此边界，没有修复功能代码。

`StageRayTargeting` 对舞台几何执行纯射线命中，`StageTapDecision.kt` 的 `stageTapOutcome` 选择舞台操作结果；前者不拥有显隐，后者不直接执行 UI 操作。二者由 `AnalogMediaStageTuningSystem` 与宿主组合使用，避免为同一次按键建立另一条独立的收起／展开路径。

### 8.2 调试组件

`DebugInputBridge.install()` 只有 `BuildConfig.DEBUG` 与 `BuildConfig.INPUT_INJECTION_ENABLED` 同时成立才安装 receiver；普通 DEBUG 包并不自动允许输入注入。`uninstall()` 注销 receiver。`SpatialVideoAspectProbeState`／`SpatialVideoAspectProbeReducer`／`SpatialVideoAspectDiagnostic` 保留比例探测逻辑，不能取代真实像素验收。操作说明见[设备调试循环](../quest-device-debug-loop.md)，本次文档任务不运行设备命令。

## 9. 扩展与验证

新增业务先选已有状态 owner 和面板；新增视觉组件先检查共享库。目录描述、内容函数、面板注册、场景节点是四个边界，须逐项确认，不能只补一个 ID 就宣布接线完成。静态场景由 MSE 授权，动态姿态只有一条提交管线。

文档核对检查源码链接、组件标识和状态标签。已有 JVM 测试覆盖目录、筛选、缩略图、舞台、输入布局、Workbench、Canvas、媒体目标及弹幕辅助逻辑；测试文件存在不代表本次已经运行。只有功能改动才按项目验证阶梯选择任务；文档更新不需要 Android 构建，也不授权安装／启动。

## 10. 文件级源码入口

下表覆盖 app 主 Kotlin 源文件；每个文件内私有函数和 DTO 由对应组件章节解释，不另登记为独立主题组件。生成代码和第三方依赖不属于本清单。

| 源文件 | 类型定位 |
| --- | --- |
| [AccountScreen.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AccountScreen.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AnalogMediaStageTuningSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AnalogMediaStageTuningSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AnalogWorkbenchSummonSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AnalogWorkbenchSummonSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AppComponentCatalogue.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppComponentCatalogue.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AppInputConsole.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppInputConsole.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AppInputController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppInputController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AppInputField.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppInputField.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AppPreferences.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppPreferences.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [AvatarImageLoader.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AvatarImageLoader.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliAccountController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliAccountController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliAppProtocol.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliAppProtocol.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliDanmaku.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliDanmaku.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliDanmakuProto.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliDanmakuProto.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliEngagementApi.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliEngagementApi.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliLoginApi.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliLoginApi.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliLoginWebView.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliLoginWebView.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliPlaybackProvider.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliPlaybackProvider.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [BilibiliSession.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliSession.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [CommentVotes.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CommentVotes.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuLaneScheduler.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLaneScheduler.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuLayout.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLayout.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuMerge.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuMerge.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuOverlay.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuOverlay.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRenderConfig.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRenderConfig.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRenderMetrics.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRenderMetrics.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRuntime.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRuntime.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DebugInputBridge.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DebugInputBridge.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementEntry.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementEntry.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementScreen.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementScreen.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [FollowButton.kt](../../app/src/main/java/com/m0e_n00b/viriviri/FollowButton.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [FollowController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/FollowController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [GrabBarHoverSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/GrabBarHoverSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [GrabPilotSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/GrabPilotSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [HostBackHandler.kt](../../app/src/main/java/com/m0e_n00b/viriviri/HostBackHandler.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImageExport.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImageExport.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImageViewerController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImageViewerController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImageViewerPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImageViewerPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveBrowseSession.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveBrowseSession.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveCenterContentPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveCenterContentPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveInputGrabBar.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputGrabBar.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveInputMethodPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputMethodPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveInputPanelHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputPanelHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveLeftPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveLeftPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaRetryPolicy.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaRetryPolicy.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaStageHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaStageHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaStatus.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaStatus.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersivePlaybackCanvasHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersivePlaybackCanvasHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersivePlaybackControlState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersivePlaybackControlState.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveRightPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveRightPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveTransportOverlayPolicy.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveTransportOverlayPolicy.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveTransportTimeline.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveTransportTimeline.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveVideoOutputConfig.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveVideoOutputConfig.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveWorkbenchHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveWorkbenchHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveWorkbenchState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveWorkbenchState.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [InputKeyboardLayout.kt](../../app/src/main/java/com/m0e_n00b/viriviri/InputKeyboardLayout.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [InputPanelDeformer.kt](../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelDeformer.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [InputPanelDistanceProfile.kt](../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelDistanceProfile.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [InputPanelPlacementSession.kt](../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelPlacementSession.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [MoviePanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/MoviePanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [MRPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/MRPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PancakeActivity.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PancakeActivity.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PanelIconButton.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PanelIconButton.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PanelLayerAlphaSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PanelLayerAlphaSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackCanvasSize.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackCanvasSize.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackDisplayRatio.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackDisplayRatio.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackQuality.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackQuality.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackResolutionOutcome.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcome.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackSpeedControl.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSpeedControl.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageCurvature.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageCurvature.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageGeometry.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageGeometry.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageGeometrySystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageGeometrySystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStagePanelRenderer.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStagePanelRenderer.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackVolumeControl.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackVolumeControl.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PointerInfoSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PointerInfoSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [RecommendationPagination.kt](../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationPagination.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [RecommendationUi.kt](../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationUi.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialAudioSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialAudioSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialManipulation.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialManipulation.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialManipulationSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialManipulationSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialPanelVisibilityController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialPanelVisibilityController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialVideoAspectDiagnostic.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoAspectDiagnostic.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialVideoAspectProbeMode.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoAspectProbeMode.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialVideoContentQuad.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoContentQuad.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [SpatialVideoSampleActivity.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [StageRayTargeting.kt](../../app/src/main/java/com/m0e_n00b/viriviri/StageRayTargeting.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [StageTapDecision.kt](../../app/src/main/java/com/m0e_n00b/viriviri/StageTapDecision.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ThumbnailRepository.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ThumbnailRepository.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [UserProfile.kt](../../app/src/main/java/com/m0e_n00b/viriviri/UserProfile.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [UserProfileScreen.kt](../../app/src/main/java/com/m0e_n00b/viriviri/UserProfileScreen.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoContext.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoContext.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoDescription.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoDescription.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoListFilter.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilter.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoListFilterBar.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilterBar.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoMetadata.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoMetadata.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoRichContent.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichContent.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoRichText.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichText.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViewerAnimation.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViewerAnimation.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViriViriApplication.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViriViriAppState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriAppState.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [WorkbenchLayoutConfig.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WorkbenchLayoutConfig.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [WristAttachedSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WristAttachedSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
