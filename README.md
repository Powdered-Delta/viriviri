<p align="center">
  <img src="app/src/main/res/drawable-nodpi/viriviri_app_icon.png" width="112" alt="ViriViri 项目图标">
</p>

# ViriViri

ViriViri 是面向 Quest 的 VR 视频客户端原型。Bilibili 是当前接入的视频平台，Horizon OS 2D 窗口与沉浸式模式共用一个 Media3 播放会话。

[当前功能](#当前功能) · [里程碑](#里程碑) · [开发与验证](#开发与验证) · [致谢](#致谢)

## 当前功能

- **观看** · 在 2D 与沉浸式模式之间切换，支持快进快退、倍速、画质、分 P／合集、弹幕、盯帧和精确跳转。
- **浏览** · Bilibili 推荐、搜索、相关视频、作者主页、投稿列表和按作者搜索投稿。观看历史包含本机记录，以及登录后可访问的云端记录。
- **沉浸** · MR 切换、可抓取幕布、尺寸与曲率调整，以及独立的沉浸输入台。输入台支持离线中文拼音和日文转换。
- **账号与互动** · 单账号登录、安全验证、点赞、投币、收藏、评论与回复。独立图片查看器支持原图和动图。
- **设置与播放信息** · 从「我的」打开设置，调整解码偏好、游客尝试 1080p、默认画质／比例／倍速、倍速列表、跳转步长、自动播放和续播。播放菜单提供实际视频轨道和解码器信息。

功能列表依据源码整理。头显运行状态见 [Quest 运行时记录](docs/quest-runtime-notes.md)。

## 里程碑

| 优先级 | 内容 |
| --- | --- |
| 下一阶段 | 「我的」增加稍后再看与收藏夹浏览。离线下载覆盖清晰度选择、任务队列、存储管理和本地播放。 |
| 后续 | 自定义配色与快速切换明暗主题。社区空降助手先考虑进度条标记和手动跳过。 |
| 暂缓 | CDN 手选与测速、缓冲参数、HDR／杜比。 |
| 独立方向 | 多账号、直播、番剧、其他真实视频平台和运行时平台切换。 |

专注于 VR 会话内的播放与应用内迷你播放器。后台音频播放和系统画中画不进入里程碑。

## 架构与文档

- [视频平台指南](docs/video-platforms.md)说明平台适配接口、能力准入与启动配置。Bilibili 是真实平台，离线 Fake 用于开发验证。
- [组件目录](docs/components/README.md)记录共享 Compose、核心契约与应用宿主。[UI 结构与术语](docs/ui-structure-and-terminology.md)记录面板注册、输入及空间实体。
- [主题验收](docs/theme-token-readiness-audit.md)记录 2D、沉浸与原生控件的主题注入，以及实机验证范围。
- 2D 使用 TextureView，沉浸使用 Spatial SDK 视频 Surface。模式切换交接现有 PlayerSession。涉及首帧和输入焦点的风险以 [Quest 运行时记录](docs/quest-runtime-notes.md) 为准。

## 开发与验证

```powershell
.\scripts\build-windows-debug.ps1
```

`assembleDebug` now depends on `:app:export`, which exports the authored
MediaRoom environment to `app/src/main/assets/scenes/` before packaging. The
Windows Meta Spatial Editor CLI is configured at:

```text
D:\Program Files\Meta Spatial Editor\v16\Resources\CLI.exe
```

### Windows / Quest 安装

在 Windows PowerShell 5.1 或 PowerShell 7 中，先连接并授权一台 Quest，然后从仓库
根目录运行：

```powershell
.\scripts\install-quest.ps1
```

脚本默认且只使用 `app\build\outputs\apk\debug\app-debug.apk`；它会定位 `adb.exe`、
列出并确认设备、输出 Windows APK 路径/大小/SHA-256，执行 `adb install -r`，再输出
`com.m0e_n00b.viriviri` 的版本与安装路径。常用显式选项：

```powershell
.\scripts\install-quest.ps1 -Apk C:\builds\viriviri-debug.apk -DeviceSerial <Quest-serial>
.\scripts\install-quest.ps1 -AdbPath C:\Android\Sdk\platform-tools\adb.exe -WhatIf
.\scripts\install-quest.ps1 -DeviceSerial <Quest-serial> -Launch
```

`-WhatIf` 会完成 APK、ADB 和设备预检，但不会安装或启动应用。设备缺失、未授权/离线、
或连接多台设备而未指定 `-DeviceSerial` 时脚本会以非零退出。`Installed package` 和
`Package path(s)` 表示安装确认，不表示 Quest 视觉验收；仍须从头显应用库启动，并按
[Quest 运行时记录](docs/quest-runtime-notes.md) 完成实际画面、输入和播放验证。

环境与设备运行时记录见 [Quest 运行时记录](docs/quest-runtime-notes.md)。

当前基线：

```text
Application: ViriViri
Package: com.m0e_n00b.viriviri
Meta Spatial SDK: 0.13.2
Target device: Quest 2 / Horizon OS Android 14
```

## 致谢

- Meta Spatial SDK 团队提供 SpatialVideoSample 和 SDK 基础能力。
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus)与 [BiliSail](https://github.com/CKopoer/BiliSail)提供播放器设置和个人页的设计参考。
- [NewPipe](https://github.com/TeamNewPipe/NewPipe)提供视频服务隔离的架构参考。
- YouTube VR 提供沉浸视频浏览与观看的产品参考。

## 许可证

本项目包含并修改了受 Meta Platform Technologies SDK License Agreement 约束的
Spatial SDK 样例材料，相关通知与上游许可证必须保留。项目整体开源许可证尚未最终
确定；在完成上游样例、SDK 与第三方依赖的兼容性审查前，请勿假定全部内容可按单一
开源许可证再授权。
