# 应用与宿主模块

本模块拥有产品会话、Bilibili 适配、Android／Spatial 宿主、运行时面板和业务 UI。观影室与驾驶舱共用会话。场景模型与静态锚点由 MSE 导出，应用负责场景可见性、环境亮度、弹幕模式和面板交互。实机结果见设备验收清单。

- [统一组件目录](../docs/components/README.md)：模块、组件 ID、实现状态及说明入口。
- [应用组件手册](../docs/components/app.md)：组件接入、所有权、生命周期、错误边界和源码索引。
- [当前 UI 结构](../docs/ui-structure-and-terminology.md)：实体父链、面板注册、状态机、输入和深度。
- [共享 UI 手册](../docs/components/shared-ui.md)与[核心契约手册](../docs/components/core.md)：可复用层的边界。

## 模块边界

`ViriViriApplication` 持有 `ViriViriAppState`；后者持有唯一 `PlayerSession`。`PancakeActivity` 和 `SpatialVideoSampleActivity` 选择输出宿主，`MRPanel` 与 `MoviePanel` 只承载嵌入式面板内容。共享 Compose 组件接收数据和回调，不持有实体、网络或视频 Surface。

应用通过 `spatial-workbench-compose` 使用 core 契约，并依赖 `input-method-engine` 和 `playback-stage-core`。后一个模块的协调器尚未取代应用中的 `PlaybackStageController`／`PlaybackStagePanelRenderer`。

## 接入顺序

1. 从现有应用状态取得数据和操作入口，沿用单一播放器。
2. 内容组件优先复用现有面板及共享 Compose 原子；新增路由不等于需要新增 Spatial 面板。
3. 面板需要的静态节点由场景授权；动态显隐、准入和生命周期由对应 Host／System 管理。
4. 变更组件时同步统一目录、专题说明和 UI 结构文档，明确实现、契约、未接线或遗留状态。

## 验证入口

纯文档改动检查链接、源码标识符和 `git diff --check`。行为改动根据项目规则选择定向 JVM 测试或 `scripts/build-windows-debug.ps1`；安装、启动、截图等设备动作须得到用户当前回合明确授权。参见[设备验收](../docs/device-acceptance.md)。
