# 应用、宿主与运行时组件手册

核对日期：2026-11-26。本文记录当前运行时入口及其源码位置。设计目标与验证记录另见对应文档。

平台内容入口专项核对：2026-11-13，仅更新编译期适配器、启动配置、媒体身份与弹幕路径；Windows JVM／APK 证据见[专项验收记录](../../.trellis/tasks/11-10-platform-provider-slice/verification.md)，不代表头显验收通过。

[统一组件目录](README.md) · [共享 UI](shared-ui.md) · [核心契约](core.md) · [应用模块入口](../../app/README.md) · [视频平台接入](../video-platforms.md)

## 1. 组件边界与接入路径

```text
ViriViriApplication -> BuiltInPlatforms.load
                       |-> PlatformConfigurationLoader -> PlatformRegistry（仅创建选中工厂）
                       `-> PlatformAppServices（VideoPlatform + 可选 B站 legacy 服务）
                           `-> ViriViriAppState
                               |-> PlatformContentSession（内容接口、能力与请求身份）
                               |-> PlaybackSource -> PlatformMediaSourceFactory
                               |                     `-> PlayerSession（一个播放器、一个活动输出）
                               |-> 图片与输入服务 / 可选业务 Controller
                               |-> PancakeActivity -> 共享 Compose + 2D 输出
                               `-> SpatialVideoSampleActivity
                                   |-> 面板注册 / ECS / 舞台渲染
                                   |-> MoviePanel / MRPanel 内容宿主
                                   `-> Host / System -> 状态、显隐、输入、几何提交
```

可复用 UI 接收状态及回调；内容能力由 app 的 [PlatformContentSession](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformContentSession.kt) 转发给选中的 [VideoPlatform](../../app/src/main/java/com/m0e_n00b/viriviri/VideoPlatform.kt)，通用 `ViriViriAppState` 不再直接构造具体 `BilibiliPlaybackProvider`。这是**编译期适配器 + 打包配置选择**，不是下载脚本、反射插件或主题 renderer。下列组件通常是 app 内部实现，不承诺外部稳定 API。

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

### 1.2 启动选择、媒体身份与能力边界

[实现，app] [Application](../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt) 与离线测试使用同一个 [BuiltInPlatforms](../../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt) 入口。打包 JSON 默认显式选择 B 站；缺失、损坏、未知 schema／平台或错误工厂身份进入可读的不可用状态，不创建 B 站作为 fallback。选择在进程启动时固定，Fake 仅在开发构建显式选择，配置不是运行时偏好。

内容身份为 `MediaIdentity(platformId, videoId, partId)`，作者为 `CreatorIdentity(platformId, creatorId)`；分集／作者 ID 是不透明字符串。`stableKey` 包含平台命名空间，列表与缓存不能只用裸 BV／CID。`Recommendation.contentId`／`authorUid` 只保留为 B 站兼容元数据，新平台不必填写。`VideoPageRequest`／`VideoPage.nextCursor` 由适配器定义游标，通用状态不解释 B 站页码或推荐偏移；短页仍可能有下一页。

播放与弹幕绑定 `ContentPlaybackRequest` 的完整媒体身份和代次，同媒体重试／切清晰度也属于新请求。`PlaybackSource` 是纯播放源描述，由 [PlatformMediaSourceFactory](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformMediaSourceFactory.kt) 构建现有 `PlayerSession` 使用的 Media3 source；适配器不创建播放器或 Surface。UI 和命令均按 `PlatformCapabilities` 准入；推荐／搜索列表、详情／相关和弹幕窗口区分错误／不支持与成功空结果。热词保留旧 best-effort 默认／上次值策略。配置约束、Fake 素材与新增适配器步骤见[视频平台接入](../video-platforms.md)。

## 2. 面板接入与空间所有权

[SpatialVideoSampleActivity](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt) 的 `registerPanels()` 包含 19 项常规注册（12 项通用、7 项驾驶舱）及 DEBUG 下 1 项手腕注册。视频 `PanelSceneObject` 直接登记到场景对象系统。

| 面板资源 | 内容／所有者 | 父级／锚点、输入与显隐 | 视频 Surface |
| --- | --- | --- | --- |
| `controls_id` | Activity／Transport View | 舞台下；Workbench 模块控制；控件负责操作回调 | 无 |
| `video_selector_panel` | `MoviePanel`／`ImmersiveLeftPanel` | 舞台左 rail；Workbench 控制；业务 UI 接收输入 | 无 |
| `mode_panel` | `ImmersiveRightPanel` | 舞台右 rail；Workbench 控制；Compose 处理 tab／行操作 | 无 |
| `mr_panel` | `MRPanel`／`GlobalNavigation` | 舞台上方；Workbench 控制；导航回调 | 无 |
| `center_content_panel` | `ImmersiveCenterContentPanel` | 观影室跟随舞台，驾驶舱挂到本场景的中心锚点；中心路由单独控制 | 无 |
| `image_viewer_panel` | `ImageViewerController`／`ImageViewerPanel` | 观影室挂左轨，驾驶舱挂右栏；宿主随场景重新挂接，查看器控制显隐 | 无 |
| `input_method_panel` | `ImmersiveInputPanelHost`／`ImmersiveInputMethodPanel` | 独立 `InputMethodAnchor` 下；输入宿主代次控制显示及准入 | 无 |
| `input_method_grab_bar_panel` | `ImmersiveInputPanelHost`／`ImmersiveInputGrabBar` | 同一输入台根；左圆抓取、右圆复位；操作管线提交 | 无 |
| `stage_backdrop_panel` | `StageBackdrop`／舞台宿主 | 舞台根下；跟随 Workbench 显隐，不承担碰撞命中 | 无 |
| `danmaku_overlay_panel` | `DanmakuOverlay` 和 CC 字幕／舞台宿主 | 同一舞台根下；首个完整几何提交成功后显示，不承担碰撞命中 | 无 |
| `grab_bar_panel` | Activity／`GrabBarHoverSystem` | Workbench 根下的视觉抓手；命中由根的碰撞体和操作绑定拥有 | 无 |
| `immersive_playback_tools` | Activity／播放辅助工具 | 独立舞台面板；由对应工具控制显隐与输入 | 无 |
| `cockpit_dock` | `CockpitDock`／Activity | 驾驶舱锚点上的曲面面板；Dock 接收模块开关及弹幕模式交互 | 无 |
| `cockpit_details`、`cockpit_right` | 驾驶舱工作台 | 两侧锚点；左侧详情，右侧播放列表和评论共用 | 无 |
| `cockpit_console_controls` | Activity／物理控制组件 | 驾驶舱物理控制锚点；透视时隐藏 | 无 |
| `cockpit_left_danmaku`、`cockpit_right_danmaku` | `CockpitDanmakuFrames` 的侧轨输出 | 两侧纵深锚点；弹幕模式及同侧工作台状态控制显隐 | 无 |
| `cockpit_helmet_hud` | `CockpitHelmetHudSystem`／头盔刻线及弹幕输出 | 跟随头显的曲面，只作显示 | 无 |
| `wrist_quick_controls_panel` | Activity／`WristAttachedSystem`／`WristQuickControls` | 双场景独立左表位；前景且可操作时显示；原生面板负责命中，隐藏不重置锁 | 无 |

相对深度由[当前实体树与坐标表](../ui-structure-and-terminology.md#2-spatial-实体树沉浸式模式)和[空间坐标](../spatial-coordinates.md)记录。视频、压暗、幕布文字的未缩放表面基准 Z 由 `PlaybackStageLayer` 给出，分别为 `0`、`+0.01`、`-0.01` 米，不等于曲面轴载体的 Z，也不用于调整工作台的绘制优先级。输入台独立定位，不继承舞台深度。不要在业务 Composable 中复制空间坐标。

`SpatialPanelVisibilityController.setVisible(slot, entity, visible)` 按实体取消旧动画，立即更新 `Visible`（隐藏时移除命中），再用默认 200 ms／4 步更新 `PanelLayerAlpha`。`clear()` 取消待执行回调，不能把它理解为自动隐藏所有实体。一个交互只经由一个宿主执行显隐状态转换。

两种沉浸式环境共用盯帧显隐规则。宿主屏蔽 Workbench 与独立面板的显示和输入，保留原路由、Dock 选择、视频 Surface 和舞台锚点。`ImmersiveInputPanelHost` 与 `WristAttachedSystem` 沿用各自的准入规则，不因暂隐重置编辑目标或腕板锁。

## 3. 会话、状态与宿主适配

| 组件 | 输入与输出 | 生命周期／错误边界 |
| --- | --- | --- |
| `ViriViriApplication`／`ViriViriAppState` | 应用级产品状态及操作；推荐、搜索、账号、播放器参数 | 宿主读取同一实例；切换窗口不另建产品会话 |
| `PlayerSession` | `setMediaSource`、`setMediaItem`；2D／沉浸式 Surface 接入 | 拒绝无效 Surface；同对象普通重复 attach 不重复绑定；按身份 detach，旧回调不清除新输出 |
| `PlaybackCaptions` | 平面／沉浸式 CC 共用字幕轨与菜单状态 | 隐身默认匿名；手动账号查询仅用于当前分 P 的字幕列表。切换媒体或账号后丢弃旧的外部字幕列表与缓存 |
| `ImmersiveMediaStageHost` | 语义目标 `immersive-video`、时钟、seek；将 core effect 转给宿主 | `attachOutputAfterHandoff` 显式重绑保留输出；`close()` 只丢弃宿主引用，不释放 SDK Surface |
| `ImmersivePlaybackCanvasHost` | core 的画布事件与语义槽位集合 | 不代表主题几何已执行；下一步仍由 Workbench 宿主转换 |
| `ImmersiveWorkbenchHost`／`ImmersiveWorkbenchReducer` | `dispatch(WorkbenchEvent)`／可见模块集合 | 模块不变时不重复应用；`applyCanvasSlots` 会折叠为一个产品事件，不是完整槽位直通 |
| `ImmersiveBrowseSessionReducer` | 打开、取消、目的地变化；是否返回播放 | 在浏览上方进入搜索不等于选择视频；真实目的地转换才触发相应返回 |
| `ImmersivePlaybackControlState`／`SeekDragPlaybackPolicy` | 播放意图与实际播放分开；保存拖动前意图 | 暂停图标按 `playWhenReady`，不是用缓冲时的 `isPlaying` 反推；拖动结束只恢复保存的意图 |
| 时间轴、覆盖策略、媒体状态、重试策略 | `ImmersiveTransportTimeline`、`syncTransportSpatialVisibility`、`immersiveMediaStatus`、`canRetryImmersiveMedia` | 重试仅在观看目的地、有选择、有错误且未解析时可用 |

Surface 交接的实际入口示意，参数须来自当前宿主拥有的资源：

```kotlin
// 同一应用级 PlayerSession；宿主退出该输出时使用原对象 detach。
appState.playerSession.beginOutputHandoff(to2d = true)
appState.playerSession.attach2dSurface(surface)
// ...该 surface 的宿主被销毁...
appState.playerSession.detachSurface(surface)
```

`beginOutputHandoff(to2d)` 在输出路由变化时清理活动绑定，不主动 seek；`reattachImmersiveSurface()` 用于明确的路由交接。窗口生命周期不拥有播放器销毁权限。详见 [Media3 交接规范](../../.trellis/spec/frontend/media3-surface-handoff.md)。

## 4. 推荐、搜索、筛选与业务 UI

| 组件组 | 接入责任 | 说明入口 |
| --- | --- | --- |
| `RecommendationContent`／`RecommendationPanel`／`VideoListPanel` | 从应用状态渲染列表、观看及搜索；回调进入现有状态操作 | [推荐播放规范](../../.trellis/spec/frontend/bilibili-recommendation-playback.md) |
| `RecommendationPagination.kt`（`applyVideoPage`／`mergeRecommendationPage`） | 前者按不透明游标准入续页，拒绝循环并暂停无新增页的自动预取；后者只负责完整媒体身份合并去重，不能用旧页长提示判断平台分页结束 | [源码](../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationPagination.kt)及对应测试 |
| `VideoListFilterState`／`VideoListFilterBar` | 状态与可视筛选入口分离；语义筛选交给选中平台映射，不把协议参数放进通用 UI | 本节下表 |
| `VideoPlatform`／`PlatformContentSession` | 推荐、搜索、热词、详情、相关、播放与弹幕的中立入口；能力、平台身份与播放代次检查 | [视频平台接入](../video-platforms.md) |
| `BilibiliVideoPlatform`／`BilibiliPlaybackProvider`／`BilibiliWbi` | B 站适配、HTTP、协议 DTO、签名；BV／CID、页码、清晰度与分段换算留在适配器 | [推荐播放规范](../../.trellis/spec/frontend/bilibili-recommendation-playback.md) |
| `VideoContextState`／`VideoContextDetails`／`ImmersiveRightPanel` | 按完整媒体身份选集、合集、相关视频；详情／相关独立加载与错误 | [右侧上下文 rail](../right-context-rail.md) |
| `VideoMetadata`／`VideoDescription` | 当前平台视频的真实元数据和说明；无网络 owner，不假定视频 ID 为 BV | [UI 内容结构](../ui-structure-and-terminology.md#5-面板内容结构) |
| `BilibiliAccountController`／登录 API、WebView、协议、Cookie／Vault、`AccountScreen` | 可选 B 站 legacy：登录流程、风险验证、身份和凭据生命周期 | [登录说明](../bilibili-login.md)、[登录规范](../../.trellis/spec/frontend/bilibili-login.md) |
| `UserProfileController`／`UserProfileScreen`／作者入口／头像 | 可选公开作者能力；`CreatorIdentity`、不透明投稿游标、主页及返回来源，不等于登录账号 | [主页头像规范](../../.trellis/spec/frontend/user-profile-avatar.md) |
| `FollowController`／`FollowButton` | 可选 B 站 legacy：关注请求、会话有效性及忙碌／失败状态 | 同上 |
| `EngagementController`／API／Entry／Screen／`CommentVotes` | 可选 B 站 legacy：点赞、投币、收藏、评论及投票；捕获账号和视频身份 | [互动规范](../../.trellis/spec/frontend/account-engagement.md) |
| `ImageViewerController`／Panel／`ViewerAnimation`／导出 | 原图、动图、保存、分享及资源释放 | [图片查看器规范](../../.trellis/spec/frontend/image-viewer.md) |
| `HostBackHandler`／`PanelIconButton` | 宿主返回与图标语义，复用现有窗口／焦点边界 | 图标固定 48 dp，tooltip 不获取焦点；`busy` 展示提交状态，业务层决定禁用 |

[PlatformAppServices](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt) 只为选中的 B 站注册 legacy 闭包，并在 AppState 状态就绪后按能力创建。Fake／不可用选择不会创建账号 owner、访问会话 Vault 或恢复 B 站登录；公开作者资料经独立 `CreatorProfileProvider` 能力提供，不视为账号协议已中立化。B 站路径的 `BilibiliPlaybackProvider.sessionCookieHeader` 仍由账号 owner 提供，图片及媒体／CDN 数据源不应继承账号凭据。互动遇到结果未知不能自动重复写入，失败与未知状态必须按专题规范区分。

### 4.1 筛选语义

源码：[VideoListFilter.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilter.kt)、[VideoListFilterBar.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilterBar.kt)。右列仅是 [BilibiliVideoPlatform](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliVideoPlatform.kt) 的协议映射；通用 UI 传递语义筛选，Fake 等适配器可本地实现。

| 输入 | 本地推荐列表 | B 站适配器的远端搜索映射 |
| --- | --- | --- |
| `COMPREHENSIVE`／`LATEST`／`DANMAKU`／`FAVORITES` | 保持输入顺序／按发布时间、弹幕数、收藏数降序 | `totalrank`／`pubdate`／`dm`／`stow` |
| 日期 `ANY`／`TODAY`／`THIS_WEEK`／`THIS_MONTH` | 不限／过去 24 小时、7 天、30 天的滚动窗口 | 不限传 null，其余使用枚举序号 |
| 时长 `ANY`／`SHORT`／`MEDIUM`／`LONG` | 不限／小于 10 分钟／10 至不足 30 分钟／至少 30 分钟 | 不限传 null，其余使用枚举序号 |

“今天”当前不是本地日历零点起算。未知发布时间在指定日期时不入选；未知时长在限定时长时不入选；缺失排序值使用最小值置后。筛选不会补取缺失元数据。

```kotlin
val filter = VideoListFilterState(sort = VideoListSort.LATEST)
val visible = filter.filterRecommendations(recommendations, nowEpochSeconds)
// Only inside the Bilibili adapter; generic callers pass filter to VideoPlatform unchanged.
val searchOptions = filter.toBilibiliSearchOptions()
```

### 4.2 富文本与评论解析

[VideoRichContent](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichContent.kt) 只解析数据，不创建网络请求或播放器。`parseCommentEmotes` 最多检查 48 个 token，丢弃空／过长 token 和无效 URL；`parseCommentPictures` 最多处理前 9 张图片，只保留可归一化 URL，尺寸仅接纳 1..100000 的值，否则留空。

`videoTimeLinks(text)` 返回字符范围与秒数，最多 200 项；拒绝 URL 片段、非法秒数及三段格式中非法分钟。UI 使用 [VideoRichText](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichText.kt)／`CommentBody` 展示；时间链接点击通过 `TextPlaybackTarget` 的完整 `MediaIdentity`、播放请求代次和实际时长准入，同视频切分集／重试后旧点击也不能 seek 新请求。图片点击交给独立查看器，不在评论行内创建第二套查看宿主。

## 5. 图片缓存与持久化

### 5.1 缩略图与头像

[ThumbnailRepository](../../app/src/main/java/com/m0e_n00b/viriviri/ThumbnailRepository.kt) 接收 URL 及可注入的公开 `requestHeaders`，生产入口由 `PlatformContentSession.imageRequestHeaders` 提供；默认不附加 B 站 Referer。头像、评论图片和独立查看器沿用同一选中平台的公开头，不获取账号 Cookie。它提供 `state`、`markLoading`、`download`、`store`、`abandon`；`download` 是阻塞工作，调用方安排线程与并发。默认已完成结果 LRU 为 80 项，正在执行的集合独立保存，避免 LRU 淘汰造成重复下载。状态为 `Loading`／`Ready`／`Failed`；失败只有 `retryFailed=true` 时重新准入。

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

系统输入法统一经 `InputFieldHandle.system()` 请求，搜索、账号和评论无需各自实现平台调用。内置键盘按钮只向活动字段转发；字段在输入模式重组后恢复自己的 Android View 和 Compose 焦点，由平台输入会话呼出系统键盘。不要在键盘 UI 中直接调用显示接口，也不要用固定一帧延迟假定交接完成。转发前校验按钮的 epoch／宿主准入，后续焦点恢复校验字段自身的有效性；系统模式主动隐藏内置键盘后，不再依赖该键盘的准入。关闭字段或切换目标后，旧请求不能抢回焦点。系统模式请求不得在新拦截器重组完成前调用任一焦点恢复接口，否则 Compose 的旧内置会话可能立即重新接线，使本次系统请求过期。控制器拒绝系统模式或旧会话身份的内置连接登记，且拒绝时不改变活动连接或代次。会话身份与正常编辑时递增的输入代次分离，避免阻止内置键盘的正常重连。调试包的 `AppInputHandoff` 日志只记录阶段、代次及焦点布尔值，不记录输入内容或字段信息。

字段在系统键盘请求期间显示紧凑进度反馈，不延迟平台调用；IME 可见信号可提前结束反馈，连接创建本身不代表键盘已显示。等待 3 秒后显示重试提示及手动“重试／内置”入口，不自动重弹。反馈受字段、请求身份、宿主准入和前台生命周期约束，取消或切换后退出；在同一字段内移动光标沿用当前模式；登录的下一字段继承所选键盘。搜索与评论可以在输入台顶部查看只读正文，登录键面只显示字段名称。调试阶段记录增加单调时钟耗时，不记录输入内容。

空间键盘及 grab/reset 工具面板使用 `NonFocusableToolPanelWindow` 保留触摸并禁止原生窗口取得输入焦点；Compose 的按键焦点属性不能替代窗口策略。策略经公开注册回调应用，并在新根视图 attach 后校验当前窗口归属再重新应用，覆盖 Presentation 重建。含输入框的窗口不得使用此策略。

密码不进入 readout、历史或预测；`readoutLabel` 仅使 TEXT 字段产生只读投影，最长 1000 个 UTF-16 单元且保持代理对边界，label 最长 80。隐藏、断开、释放和系统输入切换清理投影；它不是第二个可编辑字段。

引擎 SQLite／JNI 操作在单一工作线程，编辑回到 UI 线程，`close()` 在控制器生命周期结束时清理。空间呼出、拖动、复位、代次、距离曲线及隐身后的命中撤销见[当前空间操作与面板归属](../ui-structure-and-terminology.md#56-input_method_panel--近场输入台)；2D 宿主继续内联同一控制台。语音槽保持禁用，没有 ASR 接入。

## 7. 舞台与弹幕

### 7.1 生产舞台

2026-11-28 源码核对。驾驶舱和观影室共用以下幕布链路。切换环境不更换幕布渲染路径；舱侧和头盔弹幕独立挂载，不应用幕布形变。

| 组件／源码入口 | 负责什么 | 不负责什么 |
| --- | --- | --- |
| [PlaybackStageController](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageController.kt)／[PlaybackStageGeometrySystem](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageGeometrySystem.kt) | 参数和视频尺寸归一化为一份 `PlaybackStageLayout`；帧回调提交，缺层时等待，完整成功后才有 `appliedLayout` | 输入回调不改原生形状，命中不使用尚未提交的布局 |
| [PlaybackStagePanelRenderer](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStagePanelRenderer.kt) | 从最终视频宽高、有效半径和姿态创建同一个 SDK `PanelShape` 的视频开孔与合成层；只对压暗 UI 做 `reshape()` | 不重绑 Media3，不创建独立的视频开孔，不靠原生局部倍率再缩放一次 |
| [RetainedStageVideoOutput](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStagePanelRenderer.kt)／[Activity](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt) | 同一个解码 `PanelSurface` 上替换显示对象；Activity 管理播放器的绑定、交接和释放 | 显示对象重建不等于解码输出重建，调几何不 seek |
| [PlaybackStageDanmakuMesh.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageDanmakuMesh.kt) 的 `updateStageDanmakuMesh` | 幕布弹幕与 CC 共用全舞台透明颜色网格和有效半径，按表面原点原位更新顶点，保留 UI 输出 | 不经过视频开孔或独立文字合成层；9:16 只约束视频与字幕排版，不缩窄滚动弹幕 viewport |
| [PlaybackStageTransparency](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageTransparency.kt)／`withLayerOrder` | 在默认策略中依次绘制压暗开孔、幕布文字、Workbench 与图片查看器开孔，全部在 SDK 原生落点之前；另保留合成层 `zIndex` | 不修改 ECS 深度、视频开孔、显隐或射线命中；见[落点与遮挡实机验收](../device-acceptance.md#cockpit-order幕布文字与工作台遮挡) |

改动前看[生产渲染与回归边界](../production-stage-rendering.md)、[舞台避坑表](../../.trellis/spec/frontend/component-change-pitfalls.md#37-playback-stage-regression-triage)及[设备检查表](../device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归)。独立 `playback-stage-core` 的 `StageCoordinator` 是纯契约，不是上述生产链路或备用渲染器。

### 7.2 实际弹幕路径与遗留辅助逻辑

[实现，app] 当前路径为：`PlatformContentSession` 按当前 `ContentPlaybackRequest` 创建绑定完整媒体身份的 `DanmakuDataSource` → AppState 为该请求重用一个 `DanmakuStreamSource` → 各 `DanmakuOverlay` 的 `DanmakuCanvasRuntime` 独立管理活跃项、车道与播放时钟。视频／分集、同媒体重试或清晰度代次变化时关闭旧 stream；旧回调不能重新取得或发布到新 stream。`appliedDanmakuRequest()` 只接受已交给唯一播放器、仍匹配当前意图的完整媒体身份与代次；`DanmakuOverlayProps.playbackRequest` 是 runtime 与帧时钟重建键。解析尚未完成或失败时没有新请求的弹幕覆盖，不能用旧视频时钟加载新视频弹幕。

通用层只使用 `windowDurationMs` 和 `loadWindow(startMs, endExclusiveMs)` 的毫秒半开窗口，时长范围 100 ms–1 小时。`ensureWindowLoaded(progressMs)` 去重在途窗口，并在边界前预取；后台 executor 不在绘制线程执行网络。B 站 6 分钟 protobuf 分片与 CID 换算留在 `BilibiliVideoPlatform`，Fake 用 10 秒离线窗口。普通加载最多三次，失败后按单调时钟等待 1、2 秒。播放中的可见弹幕覆盖层定期检查当前窗口，可在退避到期后重试已失败窗口，或接替已开始且超过 45 秒的加载；含恢复在内，一个窗口最多五次尝试。成功空窗和仍在排队的加载不触发恢复。只有当前代次、当前尝试可发布数据。`reset()` 更新代次并清理缓存与重试预算，`close()` 终结 stream。异步发布补接最近事件，seek 重建当前 runtime 的活跃集合，不清空共享数据。

视频进度决定发射时刻，`DanmakuFlightClock` 按独立单调时钟推进已发射弹幕，倍速不会改变飞行速度，暂停和缓冲期间停止推进。驾驶舱的幕布、纵深与头盔弹幕由同一舞台生产者驱动，`CockpitDanmakuFrames` 把帧交给侧轨或头盔输出。`DanmakuRenderConfig`、`DanmakuRenderMetrics` 和 `danmakuBaseline` 共享实际字号、轮廓及基线几何。压暗和弹幕覆盖层均无额外的视频 Surface。

[DanmakuGroupDispatcher](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuGroupDispatcher.kt) 在到期事件和轨道之间做单次分配。幕布和头盔各使用完整轨道集合；舱侧用两组互不重叠的轨道，优先交替、不可放时尝试另一侧，固定弹幕仍留在幕布。模式切换共用逻辑轨道、占用记录和飞行时间，不重新发射已经在飞的弹幕。

滚动轨道采用 [PiliPlus 的画布轨道检查](https://github.com/bggRGjQaUbCoE/canvas_danmaku/blob/435063d093bdc0dde70616a2c30552411c9e13e0/lib/danmaku_screen.dart#L394-L415)：含描边的前一条让出入口，且后一条在前者离场前追不上，就允许同轨入场。100 ms 分桶只用于索引，发射仍按原始视频时间。固定轨道仍等完整驻留；生产运行时不排队补发，并对每个 runtime 限制同时在飞的滚动项为 240 条，固定项不占这部分预算。窄 2D Canvas 会按轨道宽度约束滚动字号，避免改尺寸后破坏已分配的同轨间距。

滚动项有数据却按数秒分批出现时，先按[分发排障与实机回归](../playback-known-issues.md#danmaku-dispatch滚动弹幕每隔数秒成批出现)检查，不改 100 ms 索引或视频开孔。

[DanmakuLaneScheduler](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLaneScheduler.kt) 的 `prepareDanmaku` → `mergeDanmakuEvents`／`scheduleDanmakuLanes` 仍有源码及测试，但不是生产 streaming 入口。`DanmakuCanvasRuntime` 持有实际生产分发器；新分发器也不接入主题组配置或跨层遮挡。

## 8. ECS 与主要系统

数据 schema 的三个组件 `SpatializedAudioPanel`、`PanelLayerAlpha`、`WristAttached` 已有[字段与消费者说明](../../app/src/main/components/README.md)；生成代码不直接编辑。以下均为 app 侧现有类，不代表新增 SDK 能力。

| System／控制器 | 当前接入 | 使用与生命周期约束 |
| --- | --- | --- |
| `SpatialAudioSystem` | `onSceneReady` 注册 | 读取头部及带音频标记的面板 Transform，写同一声道混合器；实现假定能查询到 head，不提供缺失 head 的静默回退 |
| `PanelLayerAlphaSystem` | 注册 | 消费变更的 alpha 并限制到 0..1，作用于现有面板层；不是显隐状态 owner |
| `WristAttachedSystem` | `onSceneReady` 注册 | 把活跃左手或左手柄姿态换算到手背表位并独立写世界姿态；宿主不在前景、追踪姿态不可用或腕部不在可操作范围时隐藏。`WristQuickControlAccess` 在应用进程内保留锁状态，隔离旧宿主与旧手势 |
| `ImmersiveInputPanelHost` | 注册为系统 | 输入台的打开、可见、前景宿主准入；不拥有编辑文档 |
| `SpatialManipulationSystem` | 注册 | 操作会话、轴约束、形变验证与唯一姿态提交；占用控制器不再触发舞台操作 |
| `PointerInfoSystem` | 注册，依赖操作系统后执行 | 提供左右最近命中实体和世界射线快照；不切换 UI、不拥有抓取 |
| `GrabBarHoverSystem` | 注册 | 读取指针与播放／Workbench 状态决定视觉抓手透明度和高亮 |
| `AnalogMediaStageTuningSystem` | 注册 | 舞台射线、摇杆缩放／曲率、主操作与外部点击；通过回调进入宿主，按控制器消费状态过滤 |
| `AnalogWorkbenchSummonSystem` | 注册 | 驾驶舱和 DEBUG 观影室的 A 键工作台入口，复用舞台主操作回调 |
| `CockpitRayHoverSystem` | 注册 | 读取指针快照，更新驾驶舱交互悬停态 |
| `CockpitHelmetHudSystem` | 注册 | 更新驾驶舱头盔 HUD 的头部相对位置和显隐 |
| `CockpitResetCoverSystem` | 注册 | 驱动物理复位按钮保护盖的悬停动画 |
| `PlaybackStageGeometrySystem` | 注册 | 帧执行调用统一几何提交入口，无独立参数状态 |
| `SpatialPanelVisibilityController` | 普通控制器 | 显隐动画；不属于 `SystemBase`，退出时 `clear()` 取消 Handler 回调 |
| `GrabPilotSystem` | 遗留、未注册 | handle 到 followers 的旧通用镜像算法仍保留；当前操作链由 `SpatialManipulationSystem` 承担，不能将此类描述为正在驱动抓取 |

### 8.1 指针接口的实际边界

`PointerInfoSystem` 每帧重建左右命中实体和射线快照。每一侧优先选用活跃的本地控制器，其次选用本地追踪手，射线长 5 米。`nearestRayDistanceTo(point)` 对两侧已有快照取最近距离。`rayDistanceToPoint` 对零长段、起点后方返回 null，对超过端点的投影钳到端点。开始操作仍由消费方的场景与输入准入条件决定。

`StageRayTargeting` 对舞台几何执行纯射线命中，`StageTapDecision.kt` 的 `stageTapOutcome` 选择舞台操作结果；前者不拥有显隐，后者不直接执行 UI 操作。二者由 `AnalogMediaStageTuningSystem` 与宿主组合使用，避免为同一次按键建立另一条独立的收起／展开路径。

### 8.2 调试组件

`DebugInputBridge.install()` 只有 `BuildConfig.DEBUG` 与 `BuildConfig.INPUT_INJECTION_ENABLED` 同时成立才安装 receiver；普通 DEBUG 包并不自动允许输入注入。`uninstall()` 注销 receiver。弹幕 Z、合成顺序与舞台遮挡保护仅在显式启动舞台诊断的 Debug 会话中加入播放条设置；构建号在设置的「关于」中。`SpatialVideoAspectProbeState`／`SpatialVideoAspectProbeReducer`／`SpatialVideoAspectDiagnostic` 保留比例探测逻辑，不能取代真实像素验收。操作说明见[设备调试循环](../quest-device-debug-loop.md)。

## 9. 扩展与验证

新增业务先选已有状态 owner 和面板；新增视觉组件先检查共享库。目录描述、内容函数、面板注册、场景节点是四个边界，须逐项确认，不能只补一个 ID 就宣布接线完成。静态场景由 MSE 授权，动态姿态只有一条提交管线。

文档核对检查源码链接、组件标识和状态标签。已有 JVM 测试覆盖目录、筛选、缩略图、舞台、输入布局、Workbench、Canvas、媒体目标及弹幕辅助逻辑；测试文件存在不代表本次已经运行。只有功能改动才按项目验证阶梯选择任务；文档更新不需要 Android 构建，也不授权安装／启动。

## 10. 文件级源码入口

下表列出本文涉及的 app Kotlin 源文件和常用入口。文件内私有函数和数据类型随对应组件记录。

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
| [BilibiliVideoPlatform.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliVideoPlatform.kt) | B 站中立接口适配、opaque cursor、清晰度与弹幕窗口协议映射 |
| [BuiltInPlatforms.kt](../../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt) | Application 与离线测试共用的惰性平台组合入口 |
| [CommentVotes.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CommentVotes.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [CockpitDanmaku.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CockpitDanmaku.kt) | 驾驶舱弹幕模式、舞台帧及侧轨和头盔输出 |
| [CockpitResetCoverSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CockpitResetCoverSystem.kt) | 物理复位保护盖 |
| [CockpitUi.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CockpitUi.kt) | 驾驶舱 Dock、两侧面板与物理按钮 UI |
| [CockpitWorkbenchState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/CockpitWorkbenchState.kt) | 驾驶舱工作台模块组合 |
| [DanmakuGroupDispatcher.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuGroupDispatcher.kt) | 既有输出分组、滚动轨道尾项准入和固定轨道占用 |
| [DanmakuLaneScheduler.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLaneScheduler.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuLayout.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuLayout.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuMerge.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuMerge.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuOverlay.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuOverlay.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRenderConfig.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRenderConfig.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRenderMetrics.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRenderMetrics.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuRuntime.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRuntime.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [DanmakuSource.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuSource.kt) | 单媒体身份的毫秒半开窗口数据源与显式空源 |
| [DebugInputBridge.kt](../../app/src/main/java/com/m0e_n00b/viriviri/DebugInputBridge.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementController.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementEntry.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementEntry.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [EngagementScreen.kt](../../app/src/main/java/com/m0e_n00b/viriviri/EngagementScreen.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [FakeVideoPlatform.kt](../../app/src/main/java/com/m0e_n00b/viriviri/FakeVideoPlatform.kt) | 开发构建显式选择的离线视频、分集、游标与 10 秒弹幕窗夹具 |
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
| [ImmersiveEnvironment.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveEnvironment.kt) | 场景选项、驾驶舱悬停与头盔 HUD 系统 |
| [ImmersiveInputPanelHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputPanelHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveLeftPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveLeftPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaRetryPolicy.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaRetryPolicy.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaStageHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaStageHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveMediaStatus.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveMediaStatus.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersivePlaybackCanvasHost.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersivePlaybackCanvasHost.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersivePlaybackControlState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersivePlaybackControlState.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ImmersiveRightPanel.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveRightPanel.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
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
| [PlatformAppServices.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt) | 选中内容平台与可选 B 站账号／互动服务的显式组合 |
| [PlatformConfiguration.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformConfiguration.kt) | 严格、有界的启动 JSON 配置，不读网络或运行时偏好 |
| [PlatformContentSession.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformContentSession.kt) | 中立内容协调、能力／身份检查及播放代次 |
| [PlatformMediaSourceFactory.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformMediaSourceFactory.kt) | Context-aware Media3 source 构建，支持 asset progressive 与双流合并 |
| [PlatformRegistry.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlatformRegistry.kt) | 惰性工厂快照、选中身份校验与 fail-closed 不可用实现 |
| [PlaybackCanvasSize.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackCanvasSize.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackDisplayRatio.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackDisplayRatio.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackQuality.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackQuality.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackResolutionOutcome.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcome.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackSource.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSource.kt) | 无 Android 类型的 progressive／合并播放源描述 |
| [PlaybackSpeedControl.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSpeedControl.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageController.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageController.kt) | 完整布局提交、待处理变更与角色坐标 |
| [PlaybackStageCurvature.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageCurvature.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageDanmakuMesh.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageDanmakuMesh.kt) | 两场景共用的幕布文字材质、顶点与 UV，原位更新 |
| [PlaybackStageGeometry.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageGeometry.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStageGeometrySystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageGeometrySystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [PlaybackStagePanelRenderer.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStagePanelRenderer.kt) | 原生形状提交、保留解码输出、显示对象生命周期 |
| [PlaybackStageTransparency.kt](../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackStageTransparency.kt) | 主场景透明材质排序和 SDK 开孔包装，不改合成层配置 |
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
| [VideoModels.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoModels.kt) | 带平台命名空间的媒体／作者身份、卡片与游标页 |
| [VideoPlatform.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoPlatform.kt) | 编译期平台接口、能力声明与可选公开作者资料接口 |
| [VideoRichContent.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichContent.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [VideoRichText.kt](../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichText.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViewerAnimation.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViewerAnimation.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViriViriApplication.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [ViriViriAppState.kt](../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriAppState.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [WatchHistory.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WatchHistory.kt) | 本机历史、分 P 合并与个人页历史投影 |
| [WorkbenchLayoutConfig.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WorkbenchLayoutConfig.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [WristAttachedSystem.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WristAttachedSystem.kt) | 见本文对应职责章节；源码为准确签名与默认值来源 |
| [WristQuickControls.kt](../../app/src/main/java/com/m0e_n00b/viriviri/WristQuickControls.kt) | 腕板按钮、状态标签及透视／平台能力准入；现有 Activity 执行动作 |
