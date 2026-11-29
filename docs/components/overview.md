# Spatial Workbench 组件库

Spatial Workbench 把观影应用里反复出现的页面骨架、信息栏、媒体卡片和输入控件做成可复用的 Compose 组件，供 2D 窗口和沉浸式面板按需使用。两种宿主可以共用样式和控件，各自保留页面布局、空间位置与交互逻辑。

## 可以复用什么

| 要做的事 | 从哪里开始 |
| --- | --- |
| 搭建页面或面板 | `WorkbenchPage` 提供页面框架；`SpatialPanelShell` 提供页头、主体和覆盖层插槽。 |
| 组合详情栏或视频列表 | 使用 `WorkbenchTitle`、`WorkbenchActionStrip`、`WorkbenchCreatorRow` 等组件拼装详情；`MediaThumbnailFrame` 复用封面容器。 |
| 展示输入台和候选 | `CinemaInputConsole` 提供键面和候选显示；实际字段、焦点、输入连接及离线转换由应用宿主接入。 |
| 展示短时反馈 | `TransientMessageHost` 放在现有覆盖层内，由调用方决定收到动作后做什么。 |
| 统一外观 | `WorkbenchTheme` 注入解析后的外观，组件从主题读取颜色和样式角色。 |

完整参数、示例和受控 ID 见[共享 UI 手册](shared-ui.md)。受控目录只列登记过的组件，不是模块全部可调用 API 的清单。

## 放在哪一层

| 层 | 负责什么 |
| --- | --- |
| [`spatial-workbench-core`](../../spatial-workbench-core/README.md) | 纯 Kotlin/JVM 规则和状态契约，例如主题校验、输入编辑动作和播放画布状态。 |
| [`spatial-workbench-compose`](../../spatial-workbench-compose/README.md) | 渲染 Compose 界面，接收数据、样式和回调。它是 Android library，不等于已经移植到其他平台。 |
| [`app`](app.md) | 持有业务状态、路由、字段和输入连接；注册空间面板，管理播放会话、视频输出及实际设备交互。 |

通常从现有 Compose 宿主接入，先用外壳和子组件搭好显示，把操作通过回调交回调用方。只有需要新的空间呈现时才考虑注册面板；标题、候选列表或短时提示不需要各自新增空间实体。

## 新增面板及功能

1. 先写明面板的宿主、父节点或锚点、显隐来源、输入与命中归属、相对深度，以及是否拥有视频 `Surface`。普通 UI 面板不应拥有视频输出。新功能的操作先定义在宿主或控制器，再把数据和回调传给 Compose。
2. 确认需要独立空间面板后，在[应用资源](../../app/src/main/res/values/ids.xml)声明稳定 ID，并在 `SpatialVideoSampleActivity.registerPanels()` 注册。可参考 `imageViewerPanelRegistration()`：通过 `ComposeViewPanelRegistration` 注册，使用 `setThemedContent` 接入应用主题，由 `UIPanelSettings` 指定显示尺寸。面板注册不等于已挂载或已显示。
3. 固定锚点在编辑器里放置，由 Kotlin 宿主按状态挂载与显示；运行时位置由对应宿主或 System 管理。显式处理打开、关闭和切场景，隐藏时退出命中并释放正在进行的拖拽。放置、抓取和呼出见[场景开发与变更指南](../scene-development-guide.md#面板移动与呼出)。
4. 对照[面板接入与空间所有权](app.md#2-面板接入与空间所有权)同步 [UI 结构与术语](../ui-structure-and-terminology.md)的父链和归属，按[开发指南](../development.md#验证)验证显隐、命中和原有播放是否受影响。

## 改动前的检查

- **查当前实现**：从[组件目录](README.md)找到源码和参数；空间面板的父级、深度、显隐和命中规则查 [UI 结构与术语](../ui-structure-and-terminology.md)。
- **确认事件和资源的所有者**：共享组件不接管路由、网络、输入文档或播放器。改变组件时，追到实际宿主的回调、注册或资源交接。
- **区分登记与可用**：描述符和主题解析不负责渲染，能找到引擎或契约也不代表应用已提供入口。显示、输入和媒体交接的检查重点见[组件修改避坑规范](../../.trellis/spec/frontend/component-change-pitfalls.md)。

[共享 UI 手册](shared-ui.md) · [核心契约手册](core.md) · [应用与宿主手册](app.md)
