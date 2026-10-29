# Spatial Workbench Core

纯 Kotlin/JVM 的组件、主题、输入、画布和媒体生命周期契约。模块包名为
`com.m0e_n00b.spatialworkbench.core`，使用 JDK 17，运行时仅依赖 Kotlin 标准库；
测试使用 JUnit。它不依赖 Android、Compose、Meta Spatial SDK、Media3 或应用模块。

## 从这里开始

- [统一组件目录](../docs/components/README.md)：各模块、注册组件及实现状态。
- [核心组件手册](../docs/components/core.md)：全部 18 个主源码文件的职责、API、错误和接入示例。
- [共享 UI 手册](../docs/components/shared-ui.md)：把核心数据渲染为 Compose UI。
- [应用与宿主手册](../docs/components/app.md)：网络、播放器、输入连接、实体及资源的实际所有者。

## 使用边界

应用或 UI 模块声明依赖后，传入普通 Kotlin 值并消费纯函数结果：

```kotlin
import com.m0e_n00b.spatialworkbench.core.*

val state = PlaybackCanvasReducer.reduce(
    PlaybackCanvasState(),
    PlaybackCanvasEvent.PrimaryStageAction,
)
val slots = PlaybackCanvasReducer.visibleSlots(state, CinemaTheme.create())
```

这里计算的是语义槽位集合；面板显隐、命中、计时和播放器行为由宿主执行。
主题解析或契约测试通过，也不表示场景锚点、组件组合或空间弹幕已经接入运行时。
`ThemeValidator.validate` 返回错误，`inspect` 额外返回警告与覆盖层拓扑报告。
检查外部引用时须传入真实的 `ThemeCatalogs`，不能用默认空参数证明引用存在。

本模块的 `MediaStageReducer` 与独立模块
[playback-stage-core](../playback-stage-core/README.md) 的 `StageCoordinator`
是不同层的契约。当前生产画面由应用的 `PlaybackStageController` 和
`PlaybackStagePanelRenderer` 驱动，不能把任一纯契约描述成另一条已经工作的渲染路径。

## 验证

在 Windows 项目根目录运行纯逻辑测试：

```powershell
.\gradlew.bat :spatial-workbench-core:test
.\scripts\verify-component-boundary.ps1
```

新增契约应覆盖正常输入、无效输入、陈旧事件及所有权边界。文档修改只需检查链接、
源码标识符和 `git diff --check`；本次文档补齐没有运行 Gradle 或设备验证。
