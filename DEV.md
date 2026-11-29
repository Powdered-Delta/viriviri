# viriviri 开发与贡献

## 环境与构建

- 使用 Windows PowerShell、JDK 17 和仓库自带的 Gradle Wrapper。安装 Android SDK 36 与最新 platform-tools，在 Android Studio 的本地配置或环境变量中指定 SDK。
- 使用 SDK Manager 安装 NDK (Side by side) `29.0.14206865`，用于编译 `app/src/shaders` 下的 Spatial SDK 着色器。
- 安装 Meta Spatial Editor v16。自定义安装目录可通过环境变量 `META_SPATIAL_EDITOR_CLI` 指定 CLI 可执行文件，或使用 Gradle 属性 `metaSpatialEditorCli`。属性优先于环境变量，可放入用户级 Gradle 配置。可执行文件路径留在本机配置。
- Quest 调试使用 Node.js 和 Meta 的 `metavr` CLI。SDK 依赖版本以 [版本目录](gradle/libs.versions.toml) 为准。

从仓库根目录运行：

```powershell
.\scripts\build-windows-debug.ps1
```

脚本读取 `JAVA_HOME`，也支持 `-JavaHome`。构建运行五个模块的单元测试并输出 APK、提交标识和 SHA-256。Debug APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

`:app:export` 从 `app/scenes/Main.metaspatial` 导出运行时场景。在 Meta Spatial Editor 中编辑静态布局，并检查导出产物与版本控制差异。单独验证共享 Compose 可运行 `.\gradlew.bat :spatial-workbench-compose:testDebugUnitTest`。改动应用行为、资源、场景导出或跨模块契约时，执行完整 Windows Debug 验证。纯文档改动执行 `git diff --check` 和链接检查。

## 提交贡献

1. 从目标分支创建短期分支。修复问题时记录复现步骤与预期结果。涉及场景或输入的变更先确认交互归属。
2. 把行为修改、针对性测试和对应文档放在同一个可审查的变更中。加入提交前检查差异，保留原有换行格式。凭据、机器专用路径、录屏、设备地址、本地配置和构建产物留在本机。
3. 提交 Pull Request，说明改动范围、复现步骤、验证命令与结果。涉及交互时写明验证的场景、输入方式、设备和构建版本，以及仍待验证的场景。
4. 保留上游许可证与署名。新增图片、模型、字库或音频时，在变更中说明来源和使用条件。

## 开发注意事项

- **空间界面**。静态布局由 Meta Spatial Editor 管理，Kotlin 宿主负责动态显隐、输入和生命周期，Compose 负责界面与回调。一次交互只由一个入口执行状态切换。新增或调整面板时，记录父锚点、显隐、命中归属、相对深度和 Surface 归属。 [UI 结构与术语](docs/ui-structure-and-terminology.md)
- **播放与几何**。2D 和沉浸模式共享播放会话。幕布、弹幕与命中应使用同一次几何提交的尺寸、有效半径和 Z 补偿。验证缩放、平曲切换和暂停时的画面连续性。 [舞台渲染](docs/production-stage-rendering.md) · [射线排查](docs/immersive-ray-hit-troubleshooting.md)
- **平台接入**。平台能力在边界声明，宿主依据能力决定入口和错误提示。开发可用离线 Fake 平台。 [平台适配](docs/video-platforms.md) · [组件目录](docs/components/README.md)
- **Quest 验证**。先运行 `npx -y metavr doctor` 和 `npx -y metavr device list`。使用 `app install --replace` 原位更新并保留现有数据。自动化安装、启动和截图按设备调试文档的授权要求执行。涉及画面或光标的可见效果，构建通过后优先用物理手柄复测。 [设备调试流程](docs/quest-device-debug-loop.md) · [设备验收清单](docs/device-acceptance.md)

## 界面文案与 i18n

当前面向简体中文用户，Android 默认资源使用中文，英文资源已覆盖部分入口。新增可见文案（包括无障碍描述、错误提示和 Toast）放在所属模块的 Android 资源中。Compose 使用 `stringResource`，原生 View 和宿主用 `getString` 或资源 ID。需要计数和变量时使用复数资源或格式参数。区分应用自带提示与来自视频平台的标题、评论等内容。

2026-11-26 已补齐静态抽查发现的应用与共享 Compose 英文缺项，并将推荐卡片与回退、登录、播放设置、个人主页、历史、评论以及沉浸式播放控件中的文案接入 Android 资源。画质标签继续使用 `Auto`。随后补齐搜索分类、输入键盘、两种形态的字幕菜单、评论原图查看与分享，并处理推荐、搜索、分页、视频详情和播放解析的通用错误提示。平台提供的标题、评论、字幕和服务端提示保留原文。仍需处理关注和互动、个人页加载和投稿分页、云端观看历史写入、平台能力和配置、部分沉浸式逐帧与截图诊断、内置主题名和调试菜单。最终界面覆盖以切换系统语言后的验收为准。
