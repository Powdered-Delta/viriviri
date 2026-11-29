# 统一组件目录

本目录以 2026-11-26 的源码核对为基线，播放舞台条目于 2026-11-28 专项更新。用于查找组件、确认接入方式和判断实现边界；不将静态核对当作头显验收。历史设计与研究材料不是组件 API 的来源。

## 1. 从哪里开始

| 需要做什么 | 入口 |
| --- | --- |
| 了解各模块分工、组件复用与新增面板流程 | [Spatial Workbench 组件库](overview.md) |
| 使用面板外壳、详情原子、封面、候选条或瞬时消息 | [共享 UI 组件手册](shared-ui.md) |
| 使用主题解析、目录校验、组合解析、输入／画布／媒体状态契约 | [核心契约手册](core.md) |
| 接入应用状态、播放、账号、缓存、列表、宿主、ECS 或空间系统 | [宿主与业务组件手册](app.md) |
| 查看当前实体父链、面板尺寸、可见性、输入和相对深度 | [UI 结构与术语](../ui-structure-and-terminology.md) |
| 添加抓取绑定、轴限制或键盘形变 | [空间操作与面板归属](../ui-structure-and-terminology.md) |
| 修改幕布几何、视频输出、弹幕／字幕或工作台遮挡 | [舞台组件与源码](app.md#71-生产舞台) · [生产渲染说明](../production-stage-rendering.md) |
| 开发或修改组件前排查常见陷阱与验证范围 | [Trellis 组件修改避坑规范](../../.trellis/spec/frontend/component-change-pitfalls.md) |

## 2. 模块与依赖

模块注册以 [settings.gradle.kts](../../settings.gradle.kts) 为准。

```text
app
├── spatial-workbench-compose ──api──> spatial-workbench-core
├── input-method-engine ────────api──> spatial-workbench-core
└── playback-stage-core
```

| 全部 5 个模块 | 职责与边界 | 模块说明 |
| --- | --- | --- |
| app | 应用业务、Android／Meta 宿主、唯一播放器、平台协议与实际面板注册 | [app/README](../../app/README.md) |
| spatial-workbench-core | 纯 Kotlin 契约、状态转换、主题解析及验证；不创建平台对象 | [core/README](../../spatial-workbench-core/README.md) |
| spatial-workbench-compose | Compose 视觉和回调；不拥有路由、网络、输入文档或视频输出 | [compose/README](../../spatial-workbench-compose/README.md) |
| playback-stage-core | 独立 JVM 舞台几何与资源协调契约；不是当前生产渲染器 | [stage/README](../../playback-stage-core/README.md) |
| input-method-engine | Android 离线拼音／日文引擎；通过 core 输入接口服务 app | [engine/README](../../input-method-engine/README.md) |

## 3. 目录覆盖范围与状态

这里的组件包括可复用 UI、核心行为契约、宿主适配、业务服务及 ECS 基础设施。手册按职责合并同一功能的状态类型与辅助函数，不将每个 DTO／枚举重复算成一个独立可接入组件。

| 范围 | 源码依据 | 完整清单与状态 |
| --- | --- | --- |
| 共享受控 UI：18 个描述符 | [LibraryComponents.kt](../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/LibraryComponents.kt) | [共享 UI 手册](shared-ui.md)：逐项 ID、实现、参数与限制 |
| app 受控内容：10 个描述符 | [AppComponentCatalogue.kt](../../app/src/main/java/com/m0e_n00b/viriviri/AppComponentCatalogue.kt) | [app 手册](app.md)：7 个有实现、3 个明确未实现的占位 |
| 实际面板注册：12 个通用 + 7 个驾驶舱 + 1 个 DEBUG | [SpatialVideoSampleActivity.kt](../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt) | [app 面板接入](app.md#2-面板接入与空间所有权)：不等同于上述 10 个描述符 |
| 视频开孔、解码输出、舞台文字网格与透明绘制 | [舞台组件表](app.md#71-生产舞台) | 视频显示对象直接登记，不经 `registerPanels()`；同一播放器，文字和压暗层无独立视频输出 |
| 自定义 ECS 数据：3 个 | [XML Schema](../../app/src/main/components/spatial_video_sample_components.xml) | [ECS README](../../app/src/main/components/README.md)：字段、消费者、约束 |
| core 契约与校验组件 | [core 源码](../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core) | [core 手册](core.md)：逐文件与 API 入口 |
| 业务、宿主、系统和保留工具 | [app 源码](../../app/src/main/java/com/m0e_n00b/viriviri) | [app 手册](app.md)：源码索引、生命周期及历史路径 |

状态的含义：

- **实现／运行时**：源码有接入链；仍需区分是否经过设备验收。
- **契约**：纯逻辑或元数据已实现，不等于空间适配器、组件树渲染器已经接线。
- **未接线／未实现**：有名称或描述符，没有对应实体或可达行为。
- **遗留**：源码保留，但当前生产调用链未使用；不能作为新功能接入范例。

## 4. 主题词汇与实现目录的差距

28 个描述符不等于 28 个可运行面板。三个宿主条目明确以 unimplemented 标记：focusPanel、shortsDetailsRail、shortsCommentsRail。

AppComponentCatalogue 的 themeComponentsWithoutImplementation 还显式记录了以下 **18 个未注册的主题 ID**；它们不是要在本次文档变更中实现的新组件。

| 类别 | 全部未注册 ID |
| --- | --- |
| 组合根 | default-cinema-playback-canvas |
| 系统／导航 | system-status-strip、content-navigation-slot |
| 舞台／控制 | media-stage、watch-title、transport-action-strip、seek-timeline、playback-config-popup、grab-handle |
| 竖屏 SHORTS | shorts-quiet-action-strip、shorts-details-rail、shorts-stage-controls、shorts-comments-rail |
| 浏览／上下文 | browse-panel、context-tabs、playlist-list、related-list、video-details |

部分功能已用其他名字实现，例如 transport 中的控制。未注册 ID 不等于产品功能全缺失。注册表和 ComponentCompositionResolver 已存在，但 app 没有把主题组件树转换为任意 Compose 内容的通用运行时。解析／校验成功不能据此推断主题已被应用。

AppComponentCatalogue 的 contextRail 描述仍引用旧 XML，实际 mode_panel 已由 ImmersiveRightPanel 的 Compose 注册承载。本目录记录真实实现，未修改 Kotlin 元数据。

## 5. 接入与维护规则

1. 先选择已有 owner：纯规则放 core；视觉和事件接口放 Compose；协议、路由和平台资源留在 app。静态空间实体按项目规则由场景授权。
2. 使用组件前阅读对应手册的状态与错误边界。注册描述符只提供身份和兼容性元数据；新增目录项不会自动创建面板或渲染组件。
3. 未来添加共享描述符时更新 LibraryComponents；添加 app 内容描述符时更新 AppComponentCatalogue。具体流程、冲突与覆盖测试见 app 手册。不能以占位引用宣称已经实现。
4. 每次修改组件参数、默认值、回调、所有权或生命周期，同步手册和真实源码链接。面板层级、输入或深度变化同步 UI 结构文档的图与映射表。
5. 既有专题保留细节：链接[目标架构](../immersive-ui-low-code-architecture.md)、[工作台原型](../prototypes/workbench/README.md)、[坐标约定](../spatial-coordinates.md)，避免复制出第二套几何常量。

## 6. 核对方法

文档修改不需要 Android 构建。检查相对链接指向的文件／目录、ID 与源码目录的覆盖、符号存在性、示例参数和 git diff --check。新增未实现状态不需要制造功能测试。

项目已有 [AppComponentCatalogueTest](../../app/src/test/java/com/m0e_n00b/viriviri/AppComponentCatalogueTest.kt) 固定目录唯一性、归一化命名冲突、默认主题面板内容和未注册词汇集合；它没有验证 implementationRef 对应内容真的渲染。

[边界检查脚本](../../scripts/verify-component-boundary.ps1) 检查 workbench core／Compose 的依赖和导入边界；通过不表示已完成跨平台迁移。运行测试、构建与设备验收是不同证据，具体任务见各模块 README。
