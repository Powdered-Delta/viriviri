# viriviri 开发与贡献

## 环境与构建

- 使用 Windows PowerShell、JDK 17 和仓库自带的 Gradle Wrapper。安装 Android SDK 36 与最新 platform-tools，在 Android Studio 的本地配置或环境变量中指定 SDK。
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

2026-11-26 静态抽查发现，应用主字符串表有 22 条默认资源缺英文对应项，共享 Compose 有 11 条。另有约 147 行带中文的硬编码文本候选，主要在登录、互动、播放设置、个人页和历史记录。沉浸式入口、场景菜单和播放选项也需要检查 Kotlin 原生文本及无障碍描述。默认中文路径也有英文漏项。推荐卡片的无障碍描述 `Likes` 和回退界面的 `Back to recommendations`、`Selected video` 是待资源化的例子。画质选择中的 `Auto` 作为约定标签保留。统计用于定位，实际界面覆盖以切换系统语言后的验收为准。
