# Spatial Workbench Compose

共享 Compose 组件库，提供面板外壳、详情栏原子组件、封面容器、瞬时反馈与输入台视觉组件。本文及手册以 2026-10-29 当前工作区源码为准。

- [统一组件目录](../docs/components/README.md)：模块、组件状态与维护入口。
- [共享 UI 使用手册](../docs/components/shared-ui.md)：全部 18 个受控组件、参数、示例及生命周期约束。
- [核心契约手册](../docs/components/core.md)：主题、状态与注册表。
- [应用与宿主手册](../docs/components/app.md)：业务绑定、输入连接与 Spatial 适配。

## 模块边界

当前为 Android library，使用 Compose Material，公开依赖 `:spatial-workbench-core`；构建配置见 [build.gradle.kts](build.gradle.kts)。本模块不依赖 Meta SDK、Media3 或 `:app`，不持有播放器、视频 Surface、网络或空间实体。应用通过不可变数据与回调注入业务行为。

平台无关是责任边界，不代表已经完成 Compose Multiplatform 移植。资源加载和软键盘控制仍使用 Android Compose API；[边界检查脚本](../scripts/verify-component-boundary.ps1) 将这些列为移植债务。

## 接入

宿主 Gradle 依赖为 `implementation(project(":spatial-workbench-compose"))`。在已有 Compose 内容中调用组件，按当前主题生成样式；不要为了一个标题、候选列表或消息新建 Spatial 面板。

```kotlin
import androidx.compose.material.Text
import com.m0e_n00b.spatialworkbench.compose.SpatialPanelShell
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTitle

// 放在已有 @Composable 函数体内。
SpatialPanelShell(
    header = { WorkbenchTitle(text = "视频详情") },
    mainArea = { Text("内容由宿主提供") },
    overlay = {},
)
```

[LibraryComponents.kt](src/main/java/com/m0e_n00b/spatialworkbench/compose/LibraryComponents.kt) 提供 18 个描述符及 `registry()`。它是受控 ID 表，不是按字符串自动调用 Compose 函数的渲染器。面板内容目录由应用补齐；注册描述符不等于主题动态重组已经接入运行时。

## 验证

组件或样式实现变更时，在 Windows 运行：

```powershell
.\scripts\verify-component-boundary.ps1
.\gradlew.bat :spatial-workbench-compose:testDebugUnitTest
```

已有 JVM 测试检查样式映射、封面尺寸及反馈配色，不能证明布局、焦点、点击或头显画面正确。文档改动只需检查链接、标识符及 `git diff --check`；不会因此运行构建或设备操作。
