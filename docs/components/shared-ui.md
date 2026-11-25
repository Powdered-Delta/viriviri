# 共享 UI 组件使用手册

核对日期：2026-10-29。范围是 `spatial-workbench-compose` 的全部 18 个受控组件及其样式、数据对象。组件实现均存在；其进入受控目录不代表自动主题渲染已经接线。

[统一目录](README.md) · [核心契约](core.md) · [应用与宿主](app.md) · [模块入口](../../spatial-workbench-compose/README.md)

## 1. 目录与共同责任

[LibraryComponents](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/LibraryComponents.kt) 是下表的 ID 来源。`allowedSlots` 为空表示不限制槽位；非空是契约校验范围，不是实际面板注册或显隐命令。所有条目都排除 `PanelClass.MEDIA_SURFACE`；共享 UI 不承载视频输出。

| 组件 ID | 实现 | ComponentKind | allowedSlots |
| --- | --- | --- | --- |
| `spatial-panel-shell` | `SpatialPanelShell` | `SEMANTIC_MODULE` | 不限制 |
| `workbench-panel-shell` | `WorkbenchPanelShell` | `SEMANTIC_MODULE` | 不限制 |
| `workbench-section` | `WorkbenchSection` | `STACK` | 不限制 |
| `workbench-full-height-collapse` | `WorkbenchFullHeightCollapse` | `OVERLAY` | `CONTEXT` |
| `workbench-title` | `WorkbenchTitle` | `SEMANTIC_MODULE` | `CONTEXT`, `BROWSE` |
| `workbench-secondary-text` | `WorkbenchSecondaryText` | `SEMANTIC_MODULE` | `CONTEXT`, `BROWSE` |
| `workbench-action-strip` | `WorkbenchActionStrip` | `SEMANTIC_MODULE` | `CONTEXT`, `SHORTS_DETAILS`, `SHORTS_COMMENTS` |
| `workbench-creator-row` | `WorkbenchCreatorRow` | `SEMANTIC_MODULE` | `CONTEXT` |
| `workbench-footer-action` | `WorkbenchFooterAction` | `SEMANTIC_MODULE` | `CONTEXT` |
| `content-access-badge` | `ContentAccessBadge` | `SEMANTIC_MODULE` | 不限制 |
| `media-thumbnail-frame` | `MediaThumbnailFrame` | `SEMANTIC_MODULE` | 不限制 |
| `transient-message-host` | `TransientMessageHost` | `OVERLAY` | 不限制 |
| `search-query-field` | `SearchQueryField` | `SEMANTIC_MODULE` | `BROWSE` |
| `cinema-input-console` | `CinemaInputConsole` | `SEMANTIC_MODULE` | `ACTION_SHEET` |
| `search-candidate-strip` | `SearchCandidateStrip` | `SEMANTIC_MODULE` | `ACTION_SHEET` |
| `search-input-method-board` | `SearchInputMethodBoard` | `GRID` | `ACTION_SHEET` |
| `system-ime-action-button` | `SystemImeActionButton` | `SEMANTIC_MODULE` | `ACTION_SHEET` |
| `search-actions` | `SearchActions` | `ROW` | `ACTION_SHEET` |

共享 UI 接受值、插槽和回调。路由、网络、输入连接、账号写操作、播放器、Surface 和空间姿态由宿主执行。下文签名摘录省略 `@Composable` 标记及部分通用 `modifier: Modifier = Modifier`，完整签名以各节源码链接为准。DP 是面板内视觉尺寸，不是空间米数。

## 2. 面板外壳与详情栏原子组件

源码：[SpatialPanelShell.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SpatialPanelShell.kt)、[WorkbenchPanelAtoms.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchPanelAtoms.kt)。

### SpatialPanelShell

参数为 `modifier`、`style: SpatialPanelShellStyle = SpatialPanelShellStyle()`、`header`、`toolbar`、必填 `mainArea`、`footer`、`overlay`。`header`、`toolbar`、`footer` 是 `ColumnScope` 插槽；其余为空间无关的 Compose 内容。除 `mainArea` 外，插槽默认空内容。

`SpatialPanelShellStyle` 默认透明背景、`contentPadding = 16.dp`、`sectionSpacing = 8.dp`、`showDividers = false`、`fillAvailableHeight = false`。启用填高时，主体获得剩余高度；外壳本身不会创建滚动容器。`overlay` 在外层 Box 最后绘制，不占 Column 的流式布局空间；覆盖层点击和焦点行为由其内容负责。

当前参数是 `overlay`，没有 `actionBox`。不要把架构草案中的槽位名称当作可调用参数。

### WorkbenchTheme、WorkbenchPage 与媒体卡片

[主题参数](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchTheme.kt)由调用者注入，并映射到 Material 色表、圆角与字体。组件通过组合局部读取同一份参数。活动主题缺省为默认深色。
[页面原语](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchPage.kt)提供页底、边距、头栏、媒体卡片和弹窗表面。页面调用者提供事件回调与滚动容器，标题栏提供前后操作槽，媒体卡片提供封面、正文和附加操作槽。应用页面保留原有 Back、滚动恢复、弹窗遮罩与控制器准入。
迁移列表及验证范围见[原生 UI 审计](../theme-token-readiness-audit.md#实施核对)。

### WorkbenchPanelShell 与 WorkbenchSection

两者参数同为 `style = DefaultWorkbenchPanelStyle`、`modifier`、必填 `content: @Composable ColumnScope.() -> Unit`。

- `WorkbenchPanelShell` 填满可用区域并绘制 `style.background`，不自动滚动或固定 footer。
- `WorkbenchSection` 填宽，水平内边距取样式，垂直内边距 12.dp，子项间距取 `sectionSpacing`；末尾总会绘制分隔线。外部重复叠加 Divider 会出现双线。

### WorkbenchTitle 与 WorkbenchSecondaryText

两者接受 `text: String`、`style`、`modifier`、`maxLines`。标题默认 3 行、18sp、粗体；副文默认 4 行、12sp。超长内容省略显示，数据缺失时显示什么由调用方决定，组件不补取元数据。

### WorkbenchActionStrip

参数为 `actions: List<WorkbenchActionItem>`、`style`、`modifier`。动作项字段是 `label`、`value`、`icon: ImageVector`、`enabled = true`、`selected = false`、`onClick = {}`。

组件等距排列 40.dp 图标按钮及数值文字。`label` 用作图标无障碍描述；禁用和选中仅影响显示及按钮可用性。组件不保存点赞等业务状态，也不发请求。请求中是否禁用、成功后是否选中，必须由宿主状态决定；空列表得到空动作行。

### WorkbenchCreatorRow

参数为 `name`、`detail`、`style`、`enabled = true`、`onClick = {}`。当前头像是 36.dp 色块和名称首字符，**不加载网络头像**。整行可点击，末尾有 Divider；作者 UID 校验及主页导航归宿主。需要真实头像的应用页面使用应用侧头像组件，而不是向此行传 URL。

### WorkbenchFooterAction

参数为 `label`、`icon: ImageVector`、`style`、必填 `onClick`。绘制填宽、54.dp 高的按钮；没有 `enabled` 参数。固定在底部是调用方布局的结果，组件本身没有悬浮定位或滚动状态。

### WorkbenchFullHeightCollapse

参数为 `title`、`style`、必填 `onCollapse`、`content: @Composable ColumnScope.() -> Unit`。填满区域，顶部为 48.dp 折叠按钮，然后绘制内容。组件不保存展开状态，不改变路由或面板数量；宿主决定何时用它替换原内容。

### 样式与最小接入示例

`WorkbenchPanelStyle.fromPalette(CinemaPalette)` 映射背景、表面、边框、主副文字和强调色；默认水平内边距 16.dp、分节间距 12.dp。`DefaultWorkbenchPanelStyle` 来自深色主题。主题可切换时应从当前 palette 派生同一份样式并传给全部原子组件。

以下片段放在现有 `@Composable` 函数内：

```kotlin
import androidx.compose.material.Text
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.compose.SpatialPanelShell
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSection
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTitle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText

val style = WorkbenchPanelStyle.fromPalette(CinemaPalette.DARK)
SpatialPanelShell(
    header = { WorkbenchTitle("视频详情", style = style) },
    mainArea = {
        WorkbenchSection(style = style) {
            WorkbenchSecondaryText("由宿主提供的视频信息", style = style)
        }
    },
    overlay = { Text("") },
)
```

## 3. 封面与访问标记

### MediaThumbnailFrame

源码：[MediaThumbnailFrame.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/MediaThumbnailFrame.kt)。参数为 `modifier`、`style: MediaThumbnailFrameStyle = MediaThumbnailFrameStyle()`、必填 `content: @Composable BoxScope.() -> Unit`、`overlay: @Composable BoxScope.() -> Unit = {}`。

默认尺寸 128×72.dp；占位背景为当前样式中的 `Color(0xFF24333A)`。组件先绘制主内容，再绘制覆盖插槽，默认居中。它不会下载、缓存、裁剪图片，也不会管理加载失败或重试；宿主提供不同状态的内容和角标。覆盖内容可用 BoxScope 对齐到角落。主题化时可显式覆盖占位背景。

### ContentAccessBadge

源码：[ContentAccessBadge.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/ContentAccessBadge.kt)。参数为必填 `access: ContentAccess`、`palette: CinemaPalette` 和可选 `modifier`。

`contentAccessBadgeStyle(access, palette)` 对 `STANDARD` 返回 null，不绘制；对 `CHARGING_EXCLUSIVE` 绘制“充电”，配色来自 `CHARGING_BADGE`／`CHARGING_BADGE_LABEL`。这是非交互标记，不做授权判断或播放拦截；内容访问状态由提供者映射。

```kotlin
import androidx.compose.material.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.core.ContentAccess
import com.m0e_n00b.spatialworkbench.compose.MediaThumbnailFrame
import com.m0e_n00b.spatialworkbench.compose.ContentAccessBadge

// 现有 @Composable 函数体内；真实项目的 content 使用宿主缓存快照。
MediaThumbnailFrame(
    content = { Text("封面占位") },
    overlay = {
        ContentAccessBadge(
            access = ContentAccess.CHARGING_EXCLUSIVE,
            palette = CinemaPalette.DARK,
            modifier = Modifier.align(Alignment.TopStart),
        )
    },
)
```

## 4. 瞬时反馈

源码：[TransientMessageHost.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/TransientMessageHost.kt)，队列契约见 [TransientMessageContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/TransientMessageContracts.kt)。

`TransientMessageHost(state, palette, onEvent, onAction, modifier = Modifier)` 必填参数分别为 `TransientMessageState`、`CinemaPalette`、`(TransientMessageEvent) -> Unit`、`(TransientMessage, String) -> Unit`。当前项为 null 时不绘制。宿主通过 `TransientMessageReducer.reduce` 更新队列；组件只显示 `state.current`。

组件用 `LaunchedEffect(message.id, message.durationMs)` 计时，到期发 `Advance`；离开组合时计时取消，重新挂载会重新计时。关闭按钮发 `Dismiss(id)`。动作按钮先调用 `onAction(message, action.id)`，再发 `ActionTriggered(message.id)`；回调负责业务准入及真正执行，不能再手动推进一次队列。为每条消息提供稳定且可区分的 ID。

INFO、SUCCESS 默认 3000ms，WARNING 4000ms，ERROR 6000ms；Reducer 拒绝空 ID、空文本、非正时长及非法动作。样式由 `transientMessageStyle` 映射语义颜色。消息只补充反馈，持久错误及重试入口应保留在页面中。每个可见队列只挂载一个 Host，避免重复计时和推进。

## 5. 搜索与输入台

源码：[SearchComponents.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SearchComponents.kt)。键盘编辑连接、线程和准入见[应用手册](app.md)及[输入引擎 README](../../input-method-engine/README.md)。

### SearchQueryField

必填 `value: String`、`onValueChange: (String) -> Unit`；可选 `onRequestSystemKeyboard = {}`、`label: String? = null`、`modifier`、`style`、`onRequestVoice = {}`、`focusRequester: FocusRequester? = null`。

它是单行 `OutlinedTextField`，默认标签来自搜索资源；可自建或复用 FocusRequester。系统键盘按钮先请求该字段焦点，再调用宿主回调；IME Done 仅清理焦点，**不触发搜索提交**。语音按钮只是回调，不包含 ASR。应用侧带 InputConnection 的正式字段由 `AppInputField` 管理，不能把此简化 String 字段误当作完整编辑会话。

### SearchCandidateStrip

必填 `candidates: List<SearchCandidateItem>`、`onSelect: (SearchCandidateItem) -> Unit`；可选 `modifier`、`style`、`candidateExpanded = false`、`onToggleExpanded = {}`、`onVisibleCountChanged: (Int) -> Unit = {}`。

`SearchCandidateItem` 包含 `id`、`label`。折叠行按自然宽度依次放入可见候选，溢出才显示 44.dp 展开按钮；不是固定数量或横向滚动列表。测量后的可见数量通过回调给出。选择回调返回原候选对象；宿主必须用 ID 验证它仍属于当前转换代次。空候选仍保留皮肤定义的条带高度。

### SearchInputMethodBoard

必填 `rows: List<List<SearchKeyItem>>`、`onKeyPress: (SearchKeyItem) -> Unit`；可选 `numberRows = emptyList()`、`actionKeys = emptyList()`、`modifier`、`style`、`mainOverlay = {}`。

`SearchKeyItem(id, label, hint = "", widthWeight = 1f, enabled = true)` 只描述按键。宿主把 ID 映射为输入动作；组件不会编辑文档。`enabled` 控制按钮，`widthWeight` 应为有效正权重。

数字行与动作键都为空时只绘制键盘行，并直接返回，此分支不绘制 `mainOverlay`。有数字行时按皮肤权重绘制数字／字母／动作三列；电话式键盘将原数字列和字母列的宽度合并用于数字键，`mainOverlay` 只覆盖字母列。按键通过 `focusProperties { canFocus = false }` 保持编辑目标焦点；布局数据及语言转换规则仍来自宿主。

### SystemImeActionButton

签名为 `SystemImeActionButton(onClick: () -> Unit, tint: Color, contentDescription: String? = null)`。`tint` **必填**；默认无障碍描述来自资源。按钮本身不调用系统输入法，也不管理字段焦点；真正的切换由 `onClick` 执行。`SearchQueryField` 和 `SearchActions` 会在各自包装回调中先恢复字段焦点。

已有 `InputFieldHandle` 的应用调用示例：

```kotlin
import com.m0e_n00b.spatialworkbench.core.CinemaColorRole
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.compose.SystemImeActionButton
import com.m0e_n00b.spatialworkbench.compose.composeColor

// 现有 @Composable 函数体内；handle 来自该字段的 InputFieldHandle。
SystemImeActionButton(
    onClick = handle::system,
    tint = CinemaPalette.DARK.composeColor(CinemaColorRole.SECONDARY_TEXT),
)
```

### SearchActions

必填 `onBackspace`、`onClear`、`onSearch`；可选 `modifier`、`style`、`onVoice = {}`、`onSystemIme = {}`、`onDismiss = {}`、`focusRequester: FocusRequester? = null`。所有动作参数都是 `() -> Unit`。

显示退格、语音、系统输入法、收起、清空和提交。系统输入法入口先对可选 FocusRequester 请求焦点。组件不保存查询、不执行搜索，不替宿主判断是否可提交；`onSearch` 是显式提交入口。当前无通用 `enabled` 参数，宿主回调仍须验证活跃会话与准入。

### CinemaInputConsole

它组合以上组件，必填参数及类型为：

| 参数 | 类型／责任 |
| --- | --- |
| `query`, `composition` | `String`；已提交查询与转换显示，编辑源仍归宿主 |
| `candidates` | `List<SearchCandidateItem>`；ID 应唯一并绑定当前候选代次 |
| `keyboardRows` | `List<List<SearchKeyItem>>`；字母／符号等行 |
| `candidateExpanded` | `Boolean`；由宿主保存展开状态 |
| `onQueryChanged` | `(String) -> Unit` |
| `onSelectCandidate` | `(SearchCandidateItem) -> Unit` |
| `onToggleCandidates` | `() -> Unit` |
| `onKeyPress` | `(SearchKeyItem) -> Unit` |
| `actions` | `CinemaInputConsoleActions`；退格、清空、提交必填，语音／系统输入法／收起默认空回调 |

可选项为 `showCandidateStrip = true`、`showQueryField = true`、`transparentRoot = false`、`numberRows = emptyList()`、`actionKeys = emptyList()`、`modifier`、`style`、`inputUnavailable = false`、`onRetryInput = {}`、`readout: (@Composable () -> Unit)? = null`。

- `showQueryField = true` 时头部绘制自己的查询字段；为 false 时调用可选 `readout`，不创建第二个编辑文档。应用的输入台使用后者连接已有字段。
- 独立转换区用于通用查询框、缺少只读预览或引擎错误的情形。普通文本键面为折叠候选保留固定高度；账号直输字段隐藏候选条。展开时只把折叠行放不下的候选，以网格覆盖字母列，且要求 `skin.expandedCandidatesCoverBoard = true`。
- `actionKeys` 非空时动作位于键盘动作列，不绘制底部 `SearchActions`；为空时显示底部动作栏。
- `inputUnavailable` 显示不可用、重试及系统输入法入口；重试由宿主完成，不会自动重建引擎。系统输入法入口与语音入口都只是回调。
- `transparentRoot` 只改变外壳背景，不改变 Spatial 面板透明度、命中或姿态。`showQueryField = false` 时根不抢焦点，但宿主仍须保证按钮及回调不窃取原编辑目标。

控制台仅在可见组合期间保存可见候选数量等局部视觉状态；查询、选择、转换及展开状态由参数决定。宿主切换、字段卸载、隐藏和过时代次拒绝必须在应用层执行，不依赖组件卸载代替输入连接清理。

## 6. 输入台样式与皮肤

源码：[InputConsoleStyle.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/InputConsoleStyle.kt)、[InputConsoleSkin.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/InputConsoleSkin.kt)。

`InputConsoleStyle.fromPalette(palette, shell = SpatialPanelShellStyle())` 生成外壳、转换区、候选、弹出边框、语言强调及三类按键视觉。`DefaultInputConsoleStyle` 使用深色 palette。`InputConsoleKeyStyle` 默认高 44.dp，提供普通／禁用配色；`InputConsoleCandidateStyle` 保存普通、选中及边框颜色，首候选通过描边标识，主动作键使用强调色。

`InputConsoleSkin` 只管几何，不加载位图、动画或声音，不定义输入语义。默认 `GboardQwertyInputConsoleSkin`：

| 字段 | 默认值 |
| --- | --- |
| `id` | `gboard-qwerty-v1` |
| `numberColumnWeight` / `mainColumnWeight` / `actionColumnWeight` | 0.20 / 0.65 / 0.15 |
| `sectionSpacing` / `keyRowSpacing` | 6.dp / 6.dp |
| `compositionHeight` / `candidateStripHeight` | 20.dp / 48.dp |
| `expandedCandidatesCoverBoard` | true |

构造器要求 ID 非空、列权重为正、间距非负、条带高度为正，否则抛出 `IllegalArgumentException`。改皮肤应通过 `InputConsoleStyle.copy(skin = ...)` 注入，并同时核对主列、转换区及候选区对齐；皮肤不能修复宿主的编辑代次或焦点问题。

## 7. 扩展与验证

新增可复用组件时，在此手册记录责任、真实参数、事件、状态所有者、空／错误状态，再按需要加入 `LibraryComponents.descriptors`；ID 使用 kebab-case。应用特有面板内容归应用目录，不能由库声明不属于自己的实现。注册表仅用于描述和校验，自动渲染须由另行实现的 adapter 执行。

现有验证源包括：

| 测试源码 | 当前覆盖 |
| --- | --- |
| [WorkbenchPanelStyleTest](../../spatial-workbench-compose/src/test/kotlin/com/m0e_n00b/spatialworkbench/compose/WorkbenchPanelStyleTest.kt) | palette 到原子组件样式角色映射 |
| [ContentAccessBadgeTest](../../spatial-workbench-compose/src/test/kotlin/com/m0e_n00b/spatialworkbench/compose/ContentAccessBadgeTest.kt) | 无标记／充电标记及配色 |
| [MediaThumbnailFrameTest](../../spatial-workbench-compose/src/test/kotlin/com/m0e_n00b/spatialworkbench/compose/MediaThumbnailFrameTest.kt) | 默认及自定义尺寸 |
| [TransientMessageHostTest](../../spatial-workbench-compose/src/test/kotlin/com/m0e_n00b/spatialworkbench/compose/TransientMessageHostTest.kt) | 严重性配色；不是计时或点击测试 |
| [InputConsoleStyleTest](../../spatial-workbench-compose/src/test/kotlin/com/m0e_n00b/spatialworkbench/compose/InputConsoleStyleTest.kt) | palette、默认皮肤几何及回调对象契约 |
| [AppComponentCatalogueTest](../../app/src/test/java/com/m0e_n00b/viriviri/AppComponentCatalogueTest.kt) | ID 唯一性、规范化碰撞及主题缺口集合 |

组件实现变更使用 Windows `:spatial-workbench-compose:testDebugUnitTest` 和[边界检查](../../scripts/verify-component-boundary.ps1)。这些测试不能证明实际焦点、候选布局、宿主交接或头显操作通过。仅修改说明文档时核对源码、链接及 `git diff --check` 即可；本次未运行构建或设备验证。
