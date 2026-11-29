# 开发指南

本页供从源码构建和修改 ViriViri 的贡献者使用。只需要 APK 的读者请前往[下载](../README.md#下载)。

## Windows 环境

| 依赖 | 配置 |
| --- | --- |
| PowerShell 和 Git | 在 Windows PowerShell 中从仓库根目录运行命令，使用仓库自带的 Gradle Wrapper。 |
| JDK 17 | 用 `JAVA_HOME` 或 `-JavaHome` 指定 JDK 根目录。 |
| Android SDK Platform 36 | 通过 Android Studio 的 SDK Manager 安装。若 Gradle 找不到 SDK，在根目录的 `local.properties` 中设置 `sdk.dir`，使用本机 SDK 路径。 |
| Android NDK（如构建配置要求） | 若 [`app/build.gradle.kts`](../app/build.gradle.kts) 指定了 `ndkVersion`，通过 SDK Manager 安装对应的 NDK (Side by side) 版本。 |
| Meta Spatial Editor v16 | 自定义安装路径时，用用户级 Gradle 属性 `metaSpatialEditorCli` 或环境变量 `META_SPATIAL_EDITOR_CLI` 指向 `Resources\CLI.exe`，Gradle 属性优先。参见 [Meta 的场景接入指南](https://developers.meta.com/vr/documentation/spatial-sdk/spatial-editor-using-with-sdk)。 |
| `uv` | 将 [`uv`](https://docs.astral.sh/uv/getting-started/installation/) 加入 `PATH`，供 Gradle 生成离线拼音词库。首次生成需要 Python 3.10+ 和 `pypinyin`，由 `uv` 解析和缓存。 |

项目使用的 Spatial SDK 版本在 [Gradle 版本目录](../gradle/libs.versions.toml) 中统一维护。不要提交 `local.properties` 或仅适用于本机的 CLI 路径变更。

## 构建 Debug APK

从仓库根目录运行：

```powershell
.\scripts\build-windows-debug.ps1
```

脚本默认运行应用和共享模块的 JVM 单元测试，再执行 `:app:assembleDebug`。只需要打包时可传 `-SkipTests`。打包前，`:app:export` 将 [`app/scenes/Main.metaspatial`](../app/scenes/Main.metaspatial) 导出到 `app/src/main/assets/scenes/`。

产物为 `app/build/outputs/apk/debug/app-debug.apk`。脚本结束时会打印构建提交、APK 路径、文件大小和 SHA-256。应用包名是 `com.m0e_n00b.viriviri`。

### 常见问题

- Gradle 找不到 JDK、Android SDK 或 NDK：检查 `JAVA_HOME`、`sdk.dir` 和 SDK Manager 中安装的版本。
- `:app:export` 失败：检查 Editor 的安装路径与本地 CLI 覆盖配置，确认 `CLI.exe` 能运行，且 `.metaspatial` 场景能在 Editor 中打开。
- 词库生成失败：在运行构建的同一个 PowerShell 中检查 `uv --version`，确认 `uv` 可以取得 Python 和依赖。词表格式、单独生成和待审流程见[离线拼音词库补充指南](pinyin-lexicon.md)。

## 验证

- **纯文档**：检查链接与命令示例，运行 `git diff --check`。
- **纯 Kotlin 规则或状态**：运行对应模块的 JVM 测试，例如 `.\gradlew.bat :spatial-workbench-core:test`。
- **共享 Compose**：运行 `.\gradlew.bat :spatial-workbench-compose:testDebugUnitTest`。
- **应用行为、资源、面板注册、场景或跨模块改动**：运行 `.\scripts\build-windows-debug.ps1`，按影响范围选择设备用例。

需要检查头显行为时，参见[设备验证用例](device-acceptance.md)和[开发者安装脚本](../scripts/install-quest.ps1)。在 PR 中记录使用的构建、设备与检查结果。

## 场景开发

修改沉浸场景、面板布局、曲面与射线，或调整 2D／沉浸式交接时，参见[场景开发与变更指南](scene-development-guide.md)。指南以观影室和驾驶舱为例，说明场景资源、主题、运行时和播放状态各由哪一层负责。

## 组件与本地化

- 组合页面或面板时，先查 [Spatial Workbench 组件库](components/overview.md)。空间位置、显隐和命中归相应宿主管理，入口见 [UI 结构与术语](ui-structure-and-terminology.md)。
- 新增可见文案时，在所属模块维护 Android 字符串资源。[应用资源](../app/src/main/res/values/strings.xml)和[共享组件资源](../spatial-workbench-compose/src/main/res/values/strings.xml)默认使用中文，英文对应项维护在各自的 `res/values-en/strings.xml`。资源使用约定和当前覆盖范围见[界面文案与 i18n](../DEV.md#界面文案与-i18n)。
- 修改平台适配或启动配置时，参见[视频平台指南](video-platforms.md)；提交改动前阅读[开发注意事项](../DEV.md#开发注意事项)和[贡献指南](../CONTRIBUTING.md)。
