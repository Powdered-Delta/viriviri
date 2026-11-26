# 核心组件手册

核对日期：2026-11-26。范围是 `spatial-workbench-core` 当前源码，所有 API 均位于
`com.m0e_n00b.spatialworkbench.core`。本页中的“契约”表示已有可调用的数据结构或纯逻辑，
不表示对应的空间能力已接入应用。返回 [统一目录](README.md)。

## 1. 源码与职责总表

以下覆盖模块全部 18 个主源码文件；同文件内的参数、事件、结果类型归属其入口组件。

| 源码 | 组件入口与职责 | 实现边界 |
| --- | --- | --- |
| [ThemeContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeContracts.kt) | `SpatialTheme`、`PanelSlot`、`SlotPlacement`、`ComponentNode`、`ComponentGroup`、`ThemeAction`：主题、布局及受控动作模型 | [契约] 不执行动作或创建面板 |
| [ThemeIdentity.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeIdentity.kt) | 五类身份、`PanelSpec`、`SlotBinding`、`PanelClass`、静态几何与用户设置权限 | [契约] 不持有平台实体 |
| [ThemeCatalogs.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeCatalogs.kt) | `ThemeComponentRegistry`、`ThemeComponentDescriptor`、`ThemeCatalogs`：注入外部引用目录 | [实现] 数据查询；不加载实现类 |
| [ThemeJson.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeJson.kt) | `ThemeJsonReader.read(text)`、`ThemeJsonNode`：字符串到 JSON 值 | [实现] 无文件或网络访问 |
| [ThemeSchema.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeSchema.kt) | `ThemeSchema`、`ThemeSchemaMigration`、`ThemeSchemaMigrationChain`：版本与迁移链 | [实现] 当前版本 1，默认无迁移步骤 |
| [ThemeJsonParser.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeJsonParser.kt) | `ThemeJsonParser.parse(text)`：解析、迁移、映射为 `SpatialTheme` | [实现] 仍需后续语义校验 |
| [ThemeValidator.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeValidator.kt) | `ThemeValidator.validate`／`inspect`：范围、结构、引用、组关系及配色校验 | [实现] 宿主存在性依赖注入目录 |
| [ThemeGeometry.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeGeometry.kt) | `ThemePoseComposition`：组合、求逆、重设父级及距离 | [实现] 只计算 `PoseSpec` |
| [ThemeGroups.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeGroups.kt) | `ComponentCompositionResolver`、`GrabGroupSpec`、`DefaultWorkbenchGrabGroup` | [实现／契约] 组合排序与抓取声明，不执行抓取 |
| [CinemaTheme.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/CinemaTheme.kt) | `CinemaTheme.create()`、`DefaultCinemaPlaybackCanvasGroup.create()`：编译期默认主题及配方 | [契约] fixture，不能代替场景或完整组件适配器 |
| [WorkbenchContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/WorkbenchContracts.kt) | `CinemaPalette`、浏览来源、搜索组合及验证器 | [实现／契约] 不持有缓存或编辑文档 |
| [InputContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/InputContracts.kt) | `InputEngine`、`InputComposer.reduce`、`InputSession`、`InputEdit` | [实现／契约] 引擎由外部实现，编辑由应用执行 |
| [PlaybackCanvasContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/PlaybackCanvasContracts.kt) | `PlaybackCanvasReducer.reduce`／`visibleSlots`：WATCH 交互焦点 | [实现] 不直接决定实体最终显隐 |
| [MediaStageContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/MediaStageContracts.kt) | `MediaStageTargetRegistry.create`、`MediaStageReducer.reduce`：目标身份与生命周期效果 | [实现／契约] 不执行 Surface 交接或播放器操作 |
| [MediaOverlayContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/MediaOverlayContracts.kt) | 弹幕、字幕、样式、组、测量／投影接口、分配输入输出 | [契约] 没有翻译服务或字体渲染器 |
| [MediaOverlayValidator.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/MediaOverlayValidator.kt) | `MediaOverlayValidator`、`DanmakuAllocator.allocate` | [实现] 确定性校验和单次分配，不是实时渲染调度器 |
| [TransientMessageContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/TransientMessageContracts.kt) | `TransientMessageReducer.reduce`：FIFO 消息队列 | [实现] 无计时器、业务动作执行器 |
| [ContentAccessContracts.kt](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ContentAccessContracts.kt) | `ContentAccess`、`badgeText()`：跨宿主可访问性标记 | [实现] 展示标签，不判断账号授权 |

## 2. 身份、目录与主题边界

| 身份 | 实际类型 | 含义 |
| --- | --- | --- |
| 面板实例 | `PanelId` | 一个注册面板实例 |
| 语义槽位 | `SlotId`，即 `PanelSlot` 的别名 | 一种内容／能力位置，可显式绑定多个面板 |
| UI 组件 | `ComponentId` | 组件目录中的内容实现标识 |
| 实体引用 | `EntityRef` | 由应用适配器解析的语义实体名 |
| 覆盖层目标 | `OverlaySurfaceId` | 弹幕或字幕目标，不是视频输出 |

不要把面板资源 ID、组件 ID 和槽位名称互换。`SlotBinding` 默认 `EXCLUSIVE`；
多个面板共享槽位须显式使用一致的 `MIRRORED` 或 `INDEPENDENT` 策略。
`MIRRORED` 还要求非空且一致的镜像组，重复自绑定仍是错误。

`ThemeComponentDescriptor` 的 `allowedSlots` 空集合代表不限制槽位；
`compatiblePanelClasses` 默认允许全部面板类型。实际共享 UI 目录主动排除了媒体面板类型。
`implementationRef` 只是描述字符串，注册表不通过反射调用 Compose 或加载 Kotlin 类。
`ThemeComponentRegistry.of(descriptors)` 内部按 ID 建表，重复 ID 会被后项覆盖；
调用方应像应用目录测试一样先检查唯一性，不能依赖建表函数拒绝重复。

真实的共享与宿主条目分别定义在
[LibraryComponents](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/LibraryComponents.kt)
和 [AppComponentCatalogue](../../app/src/main/java/com/m0e_n00b/viriviri/AppComponentCatalogue.kt)。
核心模块不能反向依赖应用目录。完整条目、3 个未实现宿主条目及 18 个未注册主题 ID 见
[统一目录](README.md)。当前应用没有按解析后的组件树自动构建全部 UI 的运行时链路。

### 面板几何权限

- `UI_PANEL` 允许全部 `ThemeableGeometry`，默认命中方式为 `PANEL`。
- `SCENE_PANEL` 允许尺寸、形状、偏移、旋转和 Z 顺序；不能声明任意命中或溢出覆盖。
- `MEDIA_SURFACE` 仅允许尺寸和形状，默认命中方式为 `CUSTOM_RECT`。
- 静态几何声明在 `themeableGeometry`；用户运行时调节只允许 `STAGE_SCALE`、`STAGE_HEIGHT`。
  两者不共用字段，也不代表宿主已消费主题声明。

## 3. 主题读取、迁移和校验

调用顺序是字符串 → JSON 读取 → 版本迁移 → 模型映射 → 语义校验 → 宿主适配。
文件、assets 及网络读取由调用方负责；core 的解析入口仅接收字符串。

```kotlin
import com.m0e_n00b.spatialworkbench.core.*

fun themeErrors(text: String, catalogs: ThemeCatalogs): List<ThemeValidationIssue> {
    val parsed = ThemeJsonParser.parse(text)
    val theme = parsed.theme ?: return parsed.issues
    return parsed.issues + ThemeValidator.validate(theme, catalogs)
}

val report = ThemeValidator.inspect(CinemaTheme.create())
val errors = report.issues.filter { it.severity == ThemeIssueSeverity.ERROR }
```

`ThemeParseResult.isUsable` 仅表示产生了模型且没有解析级 ERROR；
它不是整套主题的可运行证明。读取语法错误返回带偏移的 `Malformed`，映射错误通过
`MalformedField` 等问题携带字段路径。JSON 对象重复键按最后一项保留，不提供重复键拒绝保证。

当前 `ThemeSchema.CURRENT_SCHEMA_VERSION` 为 1。版本缺失或类型错误被拒绝；未来版本、
未知版本或缺失迁移步骤不会静默降级。`ThemeSchemaMigration.chain(steps, targetVersion)`
用于显式迁移链；默认链目前为空，不能声称已有正式 v1→v2 升级能力。

| 校验入口／条件 | 实际结果与调用方责任 |
| --- | --- |
| `ThemeValidator.validate(theme, catalogs)` | 只返回 ERROR；默认目录为 `ThemeCatalogs.NONE` |
| `ThemeValidator.inspect(theme, catalogs)` | 返回 `ThemeValidationReport`，包含 ERROR、WARNING 和独立的覆盖层拓扑问题 |
| 未传 `sceneAnchors`／`entities`／`components`／`overlaySurfaces` | 跳过对应外部引用存在性检查；不能证明引用实际存在 |
| 未提供抓取验证记录 | `inspect` 可报告 `UnverifiedGrabMechanism` 警告；`validate` 不返回该警告 |
| 锚点／组件／实体／Surface 引用不存在 | 注入真实目录后报告对应缺失或未知引用 |
| 父级成环、槽位所有权冲突、几何越界 | 返回具体问题，调用方阻止应用有错误的主题 |

`ThemeCatalogs` 的目录必须反映真实宿主，不能为让 fixture 通过而伪造场景锚点或注册项。
`SceneAnchorCatalog.of`、`EntityCatalog.ofNames`、`OverlaySurfaceCatalog.of` 和
`GrabMechanismVerificationCatalog.ofVerified` 是值目录构造入口；抓取“已验证”应来自实际验收记录。

主题尺寸校验范围为每边 0.15–4.0 米，圆柱半径 1.5–8.0 米、弧角 0.1–359.9 度，
pitch／roll 绝对值至多 80 度，yaw 至多 180 度，Z 顺序为 -100..100。
这些是主题模型校验边界；不要把它们误当成输入台或生产舞台的所有运行时限制。

默认 JSON 在 [themes/cinema/theme.json](../../themes/cinema/theme.json)，
编译 fixture 由 `CinemaTheme.create()` 提供。二者的一致性由已有 round-trip 测试约束，
不是“编辑 JSON 就能即时替换运行时空间布局”的承诺。

## 4. 组件组合、抓取声明与姿态

`ComponentCompositionResolver.resolve(group, registry = null)` 返回
`ResolvedComponentComposition(groupId, orderedMembers, issues)`。
成员按声明顺序、父先于子访问，包含 `children` 和 `namedSlots`。
提供目录时报告 `UnknownComponent`；声明了组件槽位且超出组允许范围时报告
`ComponentSlotNotAllowed`。结果仍保留遍历成员，调用方必须检查 `issues` 后才能使用。
它不会创建 Compose、实体或面板。

`ComponentGroupSpec` 是 `ComponentGroup` 的别名，只负责 UI 组合。
`GrabGroupSpec` 只描述抓手、成员、跟随方式、互斥和跟踪丢失策略；
`DanmakuSurfaceGroup` 描述渲染目标分配。三个组域分别校验，不应合并成一个通用组表。
`DefaultWorkbenchGrabGroup.create()` 是契约 fixture；当前应用空间操作接线见
[空间操作与面板归属](../ui-structure-and-terminology.md#58-grab_bar_panel--抓手条)，不能依据 fixture 推定采用旧 `GrabPilotSystem`。

`ThemePoseComposition.resolve(anchorWorldPose, themeLocal, parentWorldPose = null)`
计算无父级时的锚点姿态与局部偏移组合；有父级时先乘父级世界姿态的逆。
`compose`、`inverse`、`reparent`、`rotate`、`distanceMeters` 均为纯计算；
`reparent` 以保持世界姿态为目标，不写入实际 `Transform`。
长度单位为米，欧拉角单位为度，应用次序固定为 yaw → pitch → roll。
与实际场景关系的核对见 [空间坐标说明](../spatial-coordinates.md)。

## 5. 配色、浏览来源和搜索组合

`CinemaPalette` 提供 `DARK`、`LIGHT`、`HIGH_CONTRAST` 三个预设。
`color(role)` 返回 `RgbColor`；`interactionColors(role)` 派生 normal、hover、pressed、focus、disabled。
RGB 通道应在 0..255；配色范围、透明度及对比度由主题校验器检查。
颜色到 Compose 的转换属于 [共享 UI 层](shared-ui.md)，不要在 core 引入平台颜色类型。

`PlaybackBrowseOrigin` 保存推荐来源或 `SearchResults` 快照标识与滚动位置。
`BrowseOriginValidator.validate(origin)` 校验搜索来源的 cacheKey、query、snapshotId 非空以及
scrollPosition 有限且非负。`BrowseOriginResolver.continuation(origin, hasCachedSnapshot)`
在非空 cacheKey 且缓存命中时返回 `RestoreSearchResults`，否则回到推荐。
它不创建缓存，也不会验证所有字段后再调用缓存；恢复前需要调用方执行相应校验。

`SearchComposition.consume(composition, candidate)` 按 `CompositionRange` 消费一个有效范围，
返回提交文本和剩余组合串；候选为空或范围无效则返回 null。
`InputContractValidator.validate` 可提前给出 `InvalidCandidateRange`。
`acceptExternalFinalText` 将已提交查询、未确认组合和外部最终文本顺序拼接后清空候选；
这是一条纯字符串契约，不能用它取代当前应用字段的唯一编辑所有权。

## 6. 输入引擎与编辑命令

入口为 `InputComposer(engine).reduce(state, action): InputTransition`。
`InputSession` 保存语言、shift、键盘层、组合串及候选；默认中文、字母层、非敏感、revision 为 0。
实际文档文本和选择区由字段的 InputConnection／TextFieldValue 持有，core 不存第二份文档。

```kotlin
import com.m0e_n00b.spatialworkbench.core.*

fun enterOrCompose(composer: InputComposer, session: InputSession): InputTransition =
    composer.reduce(session, InputAction.Enter)
```

宿主先接收返回的 session，再按返回顺序执行 `InputEdit`。
`Compose`、`Commit`、`Finish`、`DeleteBackward`、`Clear` 作用于当前字段；
`EditorAction` 由字段决定搜索、换行或下一项，不能一律解释为网络提交。

| 行为 | 当前契约 |
| --- | --- |
| 非英文、非敏感状态下输入字母 | 调用 `InputEngine.evaluate` 产生组合与候选 |
| 引擎候选返回 | 只接受从 0 开始、非空且范围有效的候选；重新分配 revision 对应的 ID |
| 旧候选 ID／无效范围 | 不改变 session、不产生编辑命令 |
| 有组合时 Enter | 结束并提交当前显示组合，不立即执行字段动作 |
| 无组合时 Enter | 产生 `EditorAction` |
| Submit | 先完成候选，再产生 `EditorAction` |
| Reset／Clear | 前者清空组合态；后者还产生字段 Clear 编辑 |
| 敏感字段 | 不走组合预测；语言切换被忽略 |

`InputEngine` 是 `AutoCloseable`；引擎求值与资源关闭由应用同一 worker 串行负责，
编辑命令则在 UI 线程、重新核对当前字段身份后应用。`InputComposer` 不替调用方捕获引擎异常，
也不自动关闭引擎。具体离线实现和接入示例见
[输入引擎 README](../../input-method-engine/README.md)。

## 7. 播放交互画布

`PlaybackCanvasReducer.reduce(state, event)` 只改变语义焦点：

| 输入 | 状态变化 |
| --- | --- |
| `PrimaryStageAction` | QUIET_WATCH ↔ PLAYBACK；BROWSE／CONTEXT 回到 PLAYBACK |
| `OpenBrowse`／`OpenContext`／`OpenPlayback` | 进入对应画布 |
| `Dismiss` | 回到 QUIET_WATCH |
| `IdleTimeout` | 仅正在播放且位于 PLAYBACK 时回到 QUIET_WATCH |
| 从实际播放变为非播放 | 若当前为 QUIET_WATCH，则展开为 PLAYBACK |

`visibleSlots(state, theme)` 返回当前画布请求的槽位，并加入主题明确声明为 `PERSISTENT`
的槽位。其余布局里存在的槽位不会因此自动显示。定时器、最终显隐、透明度、命中及
与应用 Workbench 状态的协调由宿主负责，当前映射见
[UI 状态机](../ui-structure-and-terminology.md#4-状态机)。

## 8. 媒体目标与生命周期效果

先用 `MediaStageTargetRegistry.create(targets)` 获得注册表和问题列表。
重复 ID 会被报告且排除；视频目标不能携带 overlay 字段，overlay 必须有 surfaceId 与 anchorMode。
不要忽略问题列表后把裁掉的目标当作成功注册。

```kotlin
import com.m0e_n00b.spatialworkbench.core.*

val built = MediaStageTargetRegistry.create(
    listOf(MediaStageTargetSpec("spatial-video", MediaStageTargetKind.VIDEO_OUTPUT)),
)
check(built.issues.isEmpty())
val attached = MediaStageReducer.reduce(
    MediaStageState(registry = built.registry),
    MediaStageEvent.AttachVideoOutput("spatial-video"),
)
```

该例只得到目标身份和 `AttachVideoOutput` 效果；不会分配 Surface 或开始播放。
宿主须串行保存返回的 state，并按顺序执行 effects，平台句柄留在宿主映射中。

- 视频输出至多一个；替换时先 detach 旧目标再 attach 新目标；陈旧 detach 不清除新目标。
- `Seek` 的时间单位为毫秒，负数被忽略；overlay 清理通过 `ClearOverlayTargets` 声明。
  这里没有发给播放器的 seek 效果，播放器操作仍由调用方负责。
- 时钟必须非负，已知时长不得小于当前位置；播放变化产生 overlay pause／resume 效果。
- 舞台几何变化只清理 `STAGE_LOCKED` overlay；不自动清理 `GAZE_LOCKED`。
- 禁用或移除目标清理相关活动身份。无效、禁用或错误类型目标的激活请求是无操作。
- `StageGeometry.Flat` 要求正且有限的宽高；Cylinder 要求正且有限的半径、高度以及 0–360 度内的正弧角。

此生命周期模型与
[独立播放舞台核心](../../playback-stage-core/README.md) 的帧／资源 revision 协调不同。
当前生产渲染接线见 [生产渲染说明](../production-stage-rendering.md)。

## 9. 覆盖层、分配器与字幕扩展

`MediaOverlayValidator.validateTopology(surfaces, groups, domains = emptyList())`
校验 Surface、组、车道、层、引用和配额。`validateCaption` 校验非空身份／文本及有效起止时间；
`validateTranslation` 校验并发 1..8、超时 100..60000ms、预取 0..120000ms，以及启用时的 provider／model／语言。
车道数范围为 1..64。`OverlaySurfaceSpec.capacity` 和组／层上限是容量声明，实际运行计数由调用方提供。

`DanmakuAllocator.allocate(request)` 输入事件、组、Surface 和当前活动计数，
返回 `Assigned(ScheduledDanmakuAssignment)` 或 `Dropped`。分配先校验拓扑，再按事件车道族／方向、
可用车道和 Surface 容量筛选，并以负载和稳定哈希选一个目标。
样式快照按 Surface 基础样式 → 层覆盖 → 事件覆盖合并。

| 结果／扩展 | 边界 |
| --- | --- |
| `INVALID_TOPOLOGY` | 拓扑问题导致整次分配拒绝 |
| `NO_ELIGIBLE_SURFACE`／`NO_ELIGIBLE_LANE` | 无候选目标时的当前分类；不表示精确解释了每一个淘汰原因 |
| `surfaceIds` | 分配域；一次 `allocate` 只返回一个 assignment，不自动广播到所有 Surface |
| `duplicateTo` | 显式复制声明，分配器返回值本身不执行副本绘制 |
| `maxActiveItems`／`activeItemsByGroup` | 组声明与负载输入；当前分配器按组负载选目标，不能依赖它独立完成实时占用和全部组级限额执行 |
| `OverlayMetricsResolver`／投影／遮挡接口 | 注入测量和视点算法的契约；分配器不自行读取头部姿态或排版字体 |
| `TranslationSettings.cacheKey(cue)` | 仅构造键；关闭或必需标识缺失返回 null，不发网络请求 |
| transform 插件接口 | 提供弹幕／字幕纯转换扩展，宿主负责实际调用次序与生命周期 |

`DanmakuAllocator` 不保存车道占用、不推进时间、不绘制文本、不执行翻译或副本扩展。
当前应用使用独立的 Canvas runtime 和车道调度。驾驶舱的幕布、纵深和头盔输出由 app 层的 `CockpitDanmakuFrames` 连接，详见 [app 弹幕路径](app.md#72-实际弹幕路径与遗留辅助逻辑)。

## 10. 短时消息与内容标记

`TransientMessageReducer.reduce(state, event)` 管理当前消息及 pending FIFO。
消息要求 ID／文本非空、durationMs 为正，带 action 时其 ID／label 也须非空。
默认 INFO／SUCCESS 为 3000ms，WARNING 为 4000ms，ERROR 为 6000ms。
重复 ID 不在入队时去重，调用方应提供稳定且适当唯一的身份。
`Dismiss(id)` 仅对当前 ID 生效；`ActionTriggered(id)` 还要求当前消息有 action。
`Advance` 消费队首，计时和业务动作交由共享 `TransientMessageHost` 与应用回调执行。

`ContentAccess.STANDARD.badgeText()` 返回 null；`CHARGING_EXCLUSIVE.badgeText()` 返回“充电”。
此标记只描述展示，不授予内容访问权限，也不能替代 provider 的授权结果。

## 11. 扩展、验证与常见错误

新增契约先确定数据和执行所有者，保持 core 无平台句柄／线程／I/O；返回状态、问题或效果，
由应用适配器执行。新增主题组件应同步受控目录、唯一性测试及
[共享 UI 手册](shared-ui.md)，并检查主题与目录的差集。

| 常见错误 | 正确用法 |
| --- | --- |
| 默认主题 validate 无错误，所以场景引用已存在 | 注入真实目录，用 inspect 查看警告；查运行时适配器与验收证据 |
| 注册描述符后就会自动渲染组件树 | 注册表只是描述数据；还需有消费解析结果的宿主实现 |
| reduce 产生 effect 就表示播放器已完成操作 | 串行消费结果并执行宿主动作，分别验证实际资源与画面 |
| 把输入组合串当成字段全文 | 字段保留唯一文档；core 仅返回编辑指令 |
| allocator 通过就代表字幕／翻译／多 Surface 已工作 | 分别接入测量、调度、渲染、插件和生命周期，并独立验收 |

已有 [测试目录](../../spatial-workbench-core/src/test/kotlin/com/m0e_n00b/spatialworkbench/core)
覆盖主题解析／迁移、fixture 一致性、身份、几何／父图、组、组合解析、输入、画布、媒体生命周期、
Overlay、消息及内容标记。测试源码存在不代表本次已经执行。
在 Windows 根目录可运行 `.\gradlew.bat :spatial-workbench-core:test`；
边界检查为 `.\scripts\verify-component-boundary.ps1`。
本次仅补齐说明，不运行构建或设备操作；验证链接、符号及 Markdown 差异即可。

目标架构和迁移计划见 [低代码 UI 架构](../immersive-ui-low-code-architecture.md) 与
[主题运行时设计](../immersive-theme-runtime-design.md)；当前实体／路由事实见
[UI 结构与术语](../ui-structure-and-terminology.md)。
