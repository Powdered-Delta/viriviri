# 第二套主题接入前的原生 UI 审计

前四节保留基线 9519ba5b 的审计记录。当前迁移结果见[实施核对](#实施核对)。

核查日期 2026-11-24。范围是 2D 应用窗口和沉浸式面板内的原生 Compose／XML 界面。结论依据工作区源码和实际宿主调用点，圆角、色值和间距为源码取值。头显上的像素效果、空间裁切和射线交互待实机验证。早期播放控件和图标提示审计见[播放与导航主题 token 核对](playback-theme-token-audit.md)。

## 首要缺口

1. **宿主没有统一注入活动主题。** 2D 根节点在 `PancakeActivity` 写死 Material 主色、次色和表面色，历史调用也省略了 palette。沉浸中央面板在注册点省略 palette，依靠 `ImmersiveCenterContentPanel` 的 `CinemaPalette.DARK`，右栏另外独立创建。已接入 palette 的子控件也可能一直收到默认深色值。主题 JSON 的解析和校验已经存在，活动 UI 的传值须单独核对。见 [2D 宿主](../app/src/main/java/com/m0e_n00b/viriviri/PancakeActivity.kt#L86)、[沉浸注册](../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt#L1747)、[中央面板](../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveCenterContentPanel.kt#L16)、[主题运行时设计](immersive-theme-runtime-design.md)。
2. **页面容器含义各自定义。** `WorkbenchPanelShell` 铺整页背景，调用者再加内边距。 `SpatialPanelShell` 提供另一组透明背景和间距默认值，当前生产调用点用于输入台。首页直接使用 Column，资料、账号和评论又各自使用背景或 Surface。相同的 16 dp 目前可能来自多个不同位置。见 [Workbench 页面组件](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchPanelAtoms.kt#L38)、[SpatialPanelShell](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SpatialPanelShell.kt#L17)。
3. **颜色配置有基础，视觉维度仍缺入口。** `CinemaPalette` 已有背景、表面、正文、次级文字、危险色、边框等角色，以及 `surfaceOpacity`。`WorkbenchPanelStyle` 只映射部分角色，`surfaceStrong` 直接复用次级按钮色，`horizontalPadding` 和 `sectionSpacing` 是 16／12 dp 默认值。通用圆角和文字规格多读 Material 默认值，未由主题统一注入。输入台单独使用 `surfaceOpacity`。主题 JSON 的 `PanelShape` 记录空间形状，屏幕内卡片、浮层的 dp 圆角需要独立契约。见 [颜色定义](../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/WorkbenchContracts.kt#L6)、[输入台样式](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/InputConsoleStyle.kt#L63)、[JSON 解析](../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeJsonParser.kt#L379)。

## 按区域核对

| 区域 | 当前取值和差异 | 建议共用的部分 |
| --- | --- | --- |
| **个人／UP 主资料** | 整页使用 `style.surface`，根据 `nativeActions` 选 16 或 0 dp 页内边距，标题直接加粗。投稿行本身没有卡片底色和裁角，128×72 dp 封面只有占位底色。见 [页面](../app/src/main/java/com/m0e_n00b/viriviri/UserProfileScreen.kt#L227)、[投稿行](../app/src/main/java/com/m0e_n00b/viriviri/UserProfileScreen.kt#L324)。 | 和历史、账号统一页底、头栏、内容边界及标题字号。投稿和历史共用横向媒体卡片骨架，头像仍用圆形。 |
| **观看历史** | 页面壳使用 `style.background`，卡片使用 `style.surface`，圆角取 Material medium／small。列表间距 8 dp，封面 104×58.5 dp，卡片内距 8 dp、图文间距 12 dp，底部另含迷你播放器避让。来源用 `surfaceStrong`，等于次级按钮底。确认框单设 20 dp 内距、400 dp 最大宽度和 0.72 遮罩。见 [历史页](../app/src/main/java/com/m0e_n00b/viriviri/WatchHistoryScreen.kt)。 | 页面、卡片和确认框分别跟随对应公共样式。保留来源徽标语义，迷你播放器避让由宿主提供，封面可选紧凑尺寸。 |
| **首页、搜索发现、搜索结果、更多筛选** | 工作区固定 16 dp 内距、8 dp 区块间距；搜索栏和浮层多处 6 dp 圆角，顶部搜索框为 20 dp；结果卡片有方形底面，时长标签单设 10 sp、0.88 透明度。见 [工作区](../app/src/main/java/com/m0e_n00b/viriviri/RecommendationUi.kt#L284)、[搜索栏](../app/src/main/java/com/m0e_n00b/viriviri/RecommendationUi.kt#L435)、[卡片](../app/src/main/java/com/m0e_n00b/viriviri/RecommendationUi.kt#L745)、[筛选控件](../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilterBar.kt)。 | 共用页头、搜索输入框、筛选按钮状态、弹层和媒体卡片。网格列数、滚动位置和浮层定位继续由页面控制。 |
| **详情侧栏、分 P／合集和相关视频** | 相关视频单独定义卡片／封面／时长圆角 8／4／3 dp，列表底间距 6 dp，卡片最小高 88 dp。分 P 的文字行另有自己的边距。见 [右栏条目](../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveRightPanel.kt#L188)。 | 共用 Tabs、横向媒体卡片和时长标记。分 P 可复用列表行的字色和选中状态，保留较紧凑的结构。 |
| **登录、评论与图片查看** | 三者都取 `style.surface` 作整页／面板底。登录 16／0 dp，输入框外框 6 dp、内距 12 dp；评论面板 12 dp，评论卡片和输入框有方形描边；图片查看 12 dp 内距、6 dp 区块间距，2D 宿主另叠固定默认深色遮罩。见 [账号](../app/src/main/java/com/m0e_n00b/viriviri/AccountScreen.kt#L78)、[输入框](../app/src/main/java/com/m0e_n00b/viriviri/AccountScreen.kt#L208)、[评论](../app/src/main/java/com/m0e_n00b/viriviri/EngagementScreen.kt#L124)、[图片查看](../app/src/main/java/com/m0e_n00b/viriviri/ImageViewerPanel.kt#L76)。 | 页面壳、编辑框、描边、加载／错误状态可共用。图片预览区保留裁切、缩放及媒体底色。 |
| **确认弹窗、投币／收藏** | 历史使用面板内浮层。投币／收藏的 2D 弹窗使用 Material medium、8 dp elevation、400 dp 上限和 0.86 宽度比例。共同使用 Material 圆角仍缺少共享的边距、标题操作区与危险态规则。见 [投币／收藏容器](../app/src/main/java/com/m0e_n00b/viriviri/EngagementEntry.kt#L218)。 | 共用弹窗视觉组件和确认操作区。由两个宿主分别处理输入和返回，沉浸历史继续用页内浮层。 |
| **播放控制及盯帧、空降、音量、Select** | 2D 有固定蓝色主键、`#202936` 浮层、`#1A2230` 盯帧底色、固定黄色时间文字和固定错误色；沉浸盯帧工具另开 `darkColors()`。沉浸 Select／音量部分从 palette 取值，宽度、行高、背景及选中态透明度仍自己定义。原生 XML 播放条保留白色文字、独立图标资源、16 dp 工具条圆角。见 [2D 播放器](../app/src/main/java/com/m0e_n00b/viriviri/PancakeViewer.kt#L526)、[沉浸盯帧](../app/src/main/java/com/m0e_n00b/viriviri/ImmersivePlaybackTools.kt#L97)、[沉浸选择](../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveTransportOptions.kt#L40)、[播放栏 XML](../app/src/main/res/layout/controls.xml)、[工具条背景](../app/src/main/res/drawable/toolbar_bg.xml)。 | 共用媒体前景、遮罩、菜单表面、选择态和错误角色。原生 View 从同一份主题值映射 tint、Drawable、文字和内距。 |
| **键盘、图标提示、临时消息** | 输入台已经有 `InputConsoleStyle`，键帽、描边和候选浮层仍重复固定 4 dp 圆角。共享 tooltip 使用 `surfaceStrong`、Material small、8×4 dp、4 dp elevation；临时消息从 palette 取语义色，仍独设内容内距。见 [键盘](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SearchComponents.kt)、[图标提示](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchIconButton.kt#L116)、[消息](../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/TransientMessageHost.kt#L29)。 | 提取 tooltip 表面、前景、圆角、偏移和内距，以及消息容器样式。键盘密度可维持独立，保证按键和候选触达范围。 |

## 推荐迁移顺序

1. **先打通同一主题来源。** 在 2D 根节点和各沉浸 Compose 根注入同一份已解析的视觉参数，包括 Material colors、shapes、typography 和附加语义角色。默认深色仍由统一入口提供。原生 XML 播放栏建立少量映射，消除平行维护的颜色表。[原生颜色表](../app/src/main/res/values/colors.xml)
2. **先用资料和历史完成一组页面。** 页面壳统一管理背景、内容边距、标题栏和分隔线。横向媒体卡片管理底色、描边、卡片／封面圆角、内距、标题和次信息样式。业务槽保留关注、来源、播放进度、删除和投稿统计。首页网格与详情右栏随后套用各自密度。
3. **迁移浮层和控件状态。** 统一确认框、菜单、提示、选择和输入框的表面及前景配对，收口 hover、pressed、focused、selected、disabled、danger。显式定义遮罩和媒体前景，字幕和画面上的控件在明暗场景下维持可读性。
4. **再引入差异明显的第二套视觉参数。** 验收时让页面背景与卡片表面易于区分，并让页边距、卡片圆角、弹窗圆角、强调色与默认主题有明显差异。相同值按用途划分，例如页边距、卡片内距和焦点描边厚度。播放区域比例、头像圆形、图标触控尺寸下限、PiP 避让和沉浸空间尺寸继续按各自业务和宿主要求验证。

## 第二套主题验收

- [ ] 用两套主题分别检查 2D 和沉浸的个人资料、历史、登录、首页、搜索与详情，核对页底、头栏、卡片、边距和圆角是否按对应的语义角色变化。
- [ ] 对照网格卡片、投稿、历史和相关推荐的封面及内容边缘。验证窄窗口中标题、历史来源、返回和全局操作没有互相挤压。
- [ ] 打开更多筛选、历史清空确认、投币、收藏、音量、清晰度、盯帧和空降，查看浮层边界、文本对比和确认按钮的禁用／危险状态。
- [ ] 在头显验证 tooltip 与图标保持间隙，指针不被提示抢走。确认菜单打开后列表尺寸、视频大小和滚动位置稳定。
- [ ] 核对原生播放栏和 2D 播放控件均跟随主题，在明亮、昏暗和竖屏视频下检查文字、图标、进度条和遮罩。
- [ ] 检查切换 2D／沉浸后主题一致，播放、列表位置和资料页返回逻辑维持现有行为。

## 全量验收底表

本节从 [Manifest](../app/src/main/AndroidManifest.xml#L94)、[沉浸注册表](../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt#L587)、[浏览路由](../app/src/main/java/com/m0e_n00b/viriviri/ViriViriAppState.kt#L60) 和 [2D 播放浮层](../app/src/main/java/com/m0e_n00b/viriviri/PancakeViewer.kt#L67) 反查入口。原生范围覆盖 4 个 Activity，12 个常规沉浸注册、1 个 DEBUG 注册，以及注册表之外的直接视频输出。登录挑战、资料、历史和播放浮层按可达分支核对。原生 Compose 源码和 layout XML 另作交叉扫描，覆盖公用样式、输入和动作封装。HTML 原型和诊断界面单列。

只有样式、操作状态和事件三项都有源码及宿主验证，才可标为通过。只有两种宿主都能读取实际主题，才可把“已用 palette”记为“随主题切换”。既有回调、controller 和 reducer 的调用视为复用证据。Compose 的基础布局原语和页内展示状态可直接使用。同一用户动作的确认、防抖、处理结果及输入准入须有明确的所有者。下表“已复用”是部分通过证据。

| 可达区域及源码索引 | 已复用 | 仍存在的缺口 |
| --- | --- | --- |
| **2D 启动、应用壳、迷你播放器** · `PancakeActivity`、`styles.xml` | 共享 PlayerSession、应用状态和播放切换交接 | 启动窗口与运行时主题分别配置。2D Material 色表、迷你播放器外观和图片遮罩取固定值。顶层 Back、迷你化、关闭和遮罩优先级在宿主内布线，需逐条验证所有权。 |
| **沉浸顶栏、场景／MR 开关、返回视频、空工作台** · `MRPanel`、`ImmersiveCenterContentPanel`、`SpatialVideoSampleActivity` | WorkbenchIconButton／WorkbenchIconHint 已复用。导航通过既有应用状态与宿主回调，空工作台有专有收起规则。 | 默认 palette，顶栏容器间距和品牌控件尺寸在局部。标题栏返回视频及空白收起要各自保持单一动作归属，需用射线验证。 |
| **首页、搜索发现、分类结果、排序及高级筛选** · `RecommendationUi`、`VideoListFilterBar`、`SearchCategoryUi` | 共用筛选状态、搜索工作区路由、分页和回到原滚动位置的入口，部分控件复用公共颜色和图标 | 固定页距、卡片形状、条目间隔和字段高度。分类结果、首页网格、搜索视频结果各有渲染分支。分类和页面事件虽指向共享状态，日期弹层／筛选展开规则及焦点仍需分别验证。 |
| **详情、分 P、合集、相关推荐** · `ImmersiveLeftPanel`、`ImmersiveRightPanel`、`VideoMetadata`、`VideoDescription`、`VideoRichText` | 共享视频详情源、选集与相关视频状态、互动入口、部分 Workbench 原语。图文说明保留平台语义。 | 左栏、右栏与 2D 内容使用各自容器。时长、标题、选中态、描述文字与卡片密度仍有局部规格，部分行为由宿主回调准入。 |
| **账号、游客、短信／密码、Captcha、安全验证、网页登录** · `AccountScreen`、`BilibiliLoginWebView` | 账号网络操作、验证码倒计时和会话状态由 BilibiliAccountController 持有，原生输入走 AppInputField | 页壳、表单边距、文本框高度／圆角、按钮和进度颜色仍有局部或 Material 默认值。WebView 容器属 app，其中远端网页由哔哩哔哩提供。 |
| **我的主页、UP 主资料、投稿、关注** · `UserProfileScreen`、`FollowButton` | 2D 和沉浸用同一资料组件与资料控制器，关注动作、重试和准入复用 FollowController | 页壳、标题、投稿行、头像描边、关注按钮状态样式仍有局部定义。资料页另作生命周期与滚动协调。 |
| **历史、逐条删除、清空历史** · `WatchHistoryScreen`、`WatchHistory` | 两种宿主共用历史页、来源合并函数、历史存储与云端写入入口 | 分页游标、删除等待状态、清空确认与背景截获仍由页面自己实现。确认框暂无通用封装，页面和行的样式缺口见前表。 |
| **点赞、投币、收藏、分享、评论和回复** · `EngagementEntry`、`EngagementScreen` | 公用互动控制器、会话准入、评论页和文字输入。部分系统分享作为宿主回调。 | 互动弹窗、评论卡片、输入框、线程及恢复界面的视觉仍各自定。点赞等业务动作已共享，浮层、关闭事件和系统分享交接仍按宿主分支验证。 |
| **图片查看、保存、分享** · `ImageViewerPanel` | 共用 ImageViewerController 和 HostBackHandler，缩放、平移透过同一图片视图 | 页壳、遮罩和裁切视觉分开取值。图片手势由页面适配，系统分享由宿主提供。 |
| **2D 详情播放、全屏、控制层，以及菜单／清晰度／倍速／音量／比例／空降／分 P／简介／盯帧与隐藏态** · `PancakeViewer`、`PancakeSeekThumbnail` | 共用 PlayerSession、盯帧面板和空降编辑的部分 UI，同时复用精确帧、截图等辅助逻辑 | 浮层状态、Back 顺序、控件显隐、点击、拖动和部分播放调用由 Viewer 管理，菜单和预览视觉含局部色值。真正全屏和 PiP 需要各自验收。 |
| **沉浸播放条、Select、音量、空降、盯帧** · `ImmersivePlaybackTools`、`ImmersiveTransportOptions`、`controls.xml`、`toolbar_bg.xml` | 共享播放器和部分 2D 视觉组件，沉浸注册通过宿主适配原生 View | 原生监听器另行绑定菜单、快进快退和进度拖动。选项、音量滑条及精确步进仍有沉浸侧逻辑与状态，不能按 UI 复用推断事件统一。 |
| **输入台、字段、候选区、系统键盘与输入台抓手** · `AppInputConsole`、`AppInputField`、`ImmersiveInputMethodPanel`、`ImmersiveInputGrabBar`、`SearchComponents`、`SpatialPanelShell` | 键盘编辑事件经过 AppInputController，两个宿主复用字段和输入台。空间抓取通过现有空间输入系统。 | 输入台局部键帽圆角和间距、抓手圆底与透明度、字段外壳仍分散。输入系统切换、命中和取消保留宿主适配。 |
| **舞台视频、背板、弹幕、字幕、幕布抓手** · `DanmakuOverlay`、`DanmakuRuntime`、`grab_bar.xml` | 现有播放器、舞台几何及弹幕运行时分别持有媒体和状态 | 画面底色、字幕遮罩和抓手外观仍有局部值。媒体渲染和射线仲裁是宿主专用链路，需要分别核对，不能算通用页面组件通过。 |
| **跨页提示、标题／按钮、徽标、封面、返回** · `PanelIconButton`、`WorkbenchIconButton`、`TransientMessageHost`、`WorkbenchPanelAtoms`、`ContentAccessBadge`、`MediaThumbnailFrame`、`HostBackHandler` | 已有共享图标、提示、面板原语和消息机制，资费专属徽标使用独立 palette 色角色 | tooltip 的圆角、尺寸、偏移和 elevation，徽标内距、封面默认底色和消息布局仍有局部默认。Android tooltipText 和 2D 直接 BackHandler 另有接线。 |
| **调试、开发资源和 HTML 原型** · `debug.xml`、`mode_panel.xml`、`window_2d.xml`、`docs/prototypes/workbench/index.html` | mode panel 运行时使用 Compose。其余 XML 未发现当前原生布局引用。浏览器演示独立于 APK。 | 原型及未接线 XML 不纳入生产原生主题通过项。 |

### 可接受的明确例外

- 系统窗口边框与 Dock、系统分享选择器、系统输入法和系统权限窗口由操作系统绘制。验收应用内触发、返回和焦点交接。
- 官方网页登录及挑战页面内部、原生视频像素、外部封面和头像图像不能随 app 配色重绘。应用自己的承载容器、占位、边框和状态提示仍使用主题。
- 视频比例、头像圆形、文字可读性下限、触达尺寸下限、迷你播放器避让和空间物理布局按各自语义变化。可变的视觉参数仍各有明确的主题角色。
- 头显空间输入、视频 Surface 与 Android Activity 生命周期需要宿主适配。验收每种交互的动作所有权和共享业务逻辑；座标投影、手势和系统回调保留各自适配边界。

### 发布结论

| 验收维度 | 当前结论 | 直接反例 |
| --- | --- | --- |
| 样式由主题管控 | 待处理 | 2D 根主题写死色值；沉浸面板漏传活动主题；页面、菜单和原生播放栏有独立颜色、圆角与间距。 |
| 同类操作复用已有封装 | 部分通过 | 账号、互动、关注、文字输入已有共用控制器；历史清空确认仍由页面实现，逐帧与播放选择存在宿主分支。 |
| 事件及状态的所有权 | 部分通过，待实机验证 | 已确认共享输入控制器和互动准入；播放 Back、原生播放栏、弹窗截获及空间射线需逐宿主验证。 |

当前不能签署“除明确例外外，其余页面及组件三项均严格通过”。完成整改后，用两套主题和两个宿主进行验收并记录版本，尤其是空间命中、键盘焦点、浮层返回与播放切换。

## 实施核对

2D 的 PancakeActivity、沉浸 Activity 面板 MRPanel 和 MoviePanel、以及 SpatialVideoSampleActivity 中的八个生产 ComposeView 均调用 AppTheme.kt 的入口。两种入口将 ViriViriApplication.uiTheme 交给 WorkbenchTheme，注入 Material 色表、形状、字体及组合局部语义角色。XML 播放栏和幕布抓手在 panelSetupWithRootView 读取同一份实例。应用启动时选定默认或审计主题，切换呈现模式继续使用当前进程实例。沉浸注册的父节点、锚点、相对深度、显隐与输入分工见[空间布局与注册表](ui-structure-and-terminology.md)和[应用组件目录](components/app.md)。播放栏与抓手均无视频 Surface，媒体输出仍由舞台的独立 Surface 承载。

| 区域 | 样式 | 同类操作复用 | 事件所有权与待核对项 |
| --- | --- | --- | --- |
| 2D 启动、应用壳、迷你播放器 | 内容根、迷你播放器、遮罩取活动主题。启动画面保留启动资源。 | 沿用 PlayerSession、图标动作与播放交接。 | PancakeActivity 持有全屏、小窗、历史与返回优先级。待核对窄窗避让及模式切换。 |
| 沉浸顶栏、场景／MR、返回视频、空工作台 | 顶栏与 tooltip 继承活动主题。品牌图标与空工作台透明背景保留。 | 沿用图标及导航回调。 | 仍由顶栏、中心空白或外侧几何各自按既有准入处理。待验证射线及触发范围。 |
| 首页、搜索发现、分类、搜索结果、更多筛选 | 共用页面背景、页距、控件形状及媒体徽标。搜索页头保留输入框结构，日期选择窗口保留系统样式。 | 沿用筛选、分页及搜索路由，网格与分类继续依各自数据形态呈现。 | 搜索工作区和列表状态持有当前筛选、滚动及展开。待核对日期、焦点和窄窗口。 |
| 详情、分 P、合集、相关推荐 | 左右栏继承活动主题，相关推荐使用共享横向媒体卡片；分 P 保留紧凑行。 | 沿用详情、选集与平台元数据渲染。 | 沿用当前详情和播放上下文准入。待核对选集、封面重试和播放回跳。 |
| 账号、游客、验证码、登录挑战 | 共用页壳、页头、输入边框与按钮色；验证网页由站点绘制。 | 沿用 BilibiliAccountController、AppInputField 和已有挑战适配。 | 账号控制器持有会话及验证码，宿主管理 IME。待核对验证和退出恢复。 |
| 个人／UP 主资料、投稿、关注 | 与首页和历史共用页壳及页头，投稿使用共享卡片。保留圆形头像。 | 沿用资料控制器、关注控制器和投稿选择。 | 页面保存滚动及视图身份，宿主执行返回与视频切换。待核对回跳和页头宽度。 |
| 历史、逐条删除、清空 | 共用页壳、页头、媒体卡片和弹窗表面，清除键使用危险态。保留来源徽标及迷你播放器避让。 | 沿用历史合并、逐条删除与批量确认；历史确认与投币、收藏共用弹窗外观。 | 页面持有本机与云端勾选、确认遮罩和删除门禁。待核对 Back、输入拦截与云端结果。 |
| 点赞、投币、收藏、分享、评论 | 投币／收藏共用弹窗表面，评论接入页壳、页头及带圆角的卡片与输入框。 | 沿用互动控制器、共享字段、评论动作及系统分享回调。 | 页面保留各自的会话准入及弹窗关闭，宿主仍处理系统分享。待核对回复焦点、确认和返回。 |
| 图片查看、保存、分享 | 应用页壳、标题动作、占位与 2D 遮罩随主题，原图和动画像素保留。 | 沿用 ImageViewerController、图标动作和 HostBackHandler。 | 现有图片租约、手势与系统分享交接保持原有调用。待核对保存、分享和多窗口关闭。 |
| 2D 播放、全屏、菜单、盯帧、空降 | 主播放键用 mainColor，时间轴、字幕和预览用媒体对比角色，工具和弹层随 Material／主题。 | 沿用 PlayerSession，与沉浸共用盯帧、空降编辑及预览组件。 | PancakeViewer 管理工具、菜单、拖动和 Back。待核对全屏、小窗与明暗视频。 |
| 沉浸原生控制条、Select、音量、空降、盯帧 | 原生主题映射设置文字、图标、进度、主播放键状态及工具栏背景；Compose 工具读取同一主题。 | 沿用共享播放工具和速度、音量状态表示。 | 原生监听器继续拥有播放、快进／快退和时间轴输入；沉浸宿主持有 Select 与工具显隐。待核对射线拖动、焦点和图标更新。 |
| 输入台、候选区、系统键盘、输入抓手 | 2D／沉浸缺省键盘色从活动 palette 派生。圆角、按压和键盘布局继续由独立 InputConsoleStyle／InputConsoleSkin 控制。 | 沿用共享编辑与适配，系统键盘保留系统外观。 | AppInputController 持有代次和连接，抓取与复位沿用空间管线。待核对命中及焦点交接。 |
| 舞台、背板、弹幕、字幕、幕布抓手 | 视频底、字幕前景／遮罩、背板和原生抓手读取媒体角色。弹幕内容颜色及背景调暗量保留各自语义。 | 沿用弹幕运行时、媒体输出和幕布操作系统。 | 舞台几何、媒体 Surface、抓取与射线仲裁由现有宿主拥有。待核对层次、对比与抓手触达。 |
| 提示、标题／按钮、徽标、封面、返回 | 共享提示与临时消息使用语义样式，资费徽标保留独立颜色。Android tooltip 由系统绘制。 | 复用 WorkbenchIconButton、WorkbenchIconHint、WorkbenchPageHeader、WorkbenchMediaCard 和现有返回适配。 | 提示不接收触摸和焦点，提示出现和消失、消息分发及返回优先级仍需宿主验证。 |
| 手腕快捷面板 | 按钮、状态色和提示复用 `WorkbenchIconButton`，底色读取 `surfaceStrong`。 | 使用现有灯光、弹幕和幕布交互入口。 | 属于生产面板；待头显核对暗场对比度和悬停命中。 |
| 调试、开发资源、HTML 原型 | 保留底表范围及例外。 | 调试项仅出现在 Debug 播放条设置。 | 生产核对无需运行原型。 |

审计参数使用浅色页面背景、奶色卡片、紫色主播放键及更大的页边距与弹窗圆角。Windows 上使用项目 JDK 运行 `.\gradlew.bat -Pviriviri.themeAudit=true :app:assembleDebug` 可生成审计包。常规 Windows 构建使用默认深色。该选项仅在 Debug 中生效。

三项结论按源码核对填写。设备验收仍包括两套主题的页面截图、窄窗口标题与操作区、播放和滚动恢复、射线命中、键盘焦点与浮层关闭。现场验证前保持上方检查项未勾选。

### 验证范围

- `AppThemeTest` 在 Windows 核对应用启动时的主题选择、mainColor 的面板映射、备选页距和圆角，以及两套参数在纯白画面上合成后的播放栏文字与进度对比度。
- 生产入口的注入路径和现有回调分工通过源码核对。共享库边界检查通过，仍报告既有的三项 Compose 多平台移植债务。

- Windows 最终构建通过。常规包通过项目构建脚本及各模块单元测试，审计包通过独立构建与三项主题测试。两份 APK 已分别保存在 app/build/outputs/apk/debug 下。
