<p align="center">
  <img src="app/src/main/res/drawable-nodpi/viriviri_app_icon.png" width="112" alt="viriviri 项目图标">
</p>

# viriviri

viriviri 是面向 Meta Quest 的 Bilibili 视频客户端。在 Horizon OS 2D 窗口与沉浸式模式之间切换时，继续使用同一个播放会话。

[当前功能](#当前功能) · [GitHub Releases](https://github.com/Powdered-Delta/viriviri/releases) · [Roadmap](#roadmap) · [开发与贡献](DEV.md)

## 当前功能

- **播放** · 清晰度、倍速、快进快退、精确跳转、盯帧、分 P、合集和续播。
- **沉浸观看** · 观影室与驾驶舱、透视切换、独立的场景和画面亮度、可拖动的曲面幕布。驾驶舱提供 Dock、可开关的头盔刻线和三种弹幕模式。
- **浏览** · 推荐、搜索、相关推荐、作者主页和投稿搜索。观看历史按视频合并分 P，保留最近观看的一 P 和进度。
- **账号与互动** · 支持游客模式和单账号登录。登录后可浏览云端历史，以及点赞、投币、收藏和评论。评论图片可打开原图或动图。
- **输入与设置** · 独立沉浸输入台支持离线中文拼音和日文转换。「我的」提供主题、配色和播放偏好设置。

## Release

发布包和更新记录集中在 [GitHub Releases](https://github.com/Powdered-Delta/viriviri/releases)。目前尚未发布公开版本。源码构建方法见 [开发与贡献](DEV.md)。

## Roadmap

| 阶段 | 内容 |
| --- | --- |
| 下一步 | 复测播放和沉浸交互，补齐「稍后再看」与收藏夹浏览。 |
| 计划中 | 离线下载和本地播放，包括清晰度选择、任务队列和存储管理。 |
| 后续探索 | 空降助手的进度条标记和手动跳过。 |
| 独立方向 | 多账号、直播、番剧和其他视频平台。 |

更多取舍见 [基础设施 Roadmap](docs/infrastructure-roadmap.md)。

## 致谢

- Meta Spatial SDK 团队提供 SpatialVideoSample 和 SDK 基础能力。
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus) 与 [BiliSail](https://github.com/CKopoer/BiliSail) 提供播放器设置和个人页的设计参考。
- [NewPipe](https://github.com/TeamNewPipe/NewPipe) 提供视频服务隔离的架构参考。
- YouTube VR 提供沉浸视频浏览与观看的产品参考。

## 许可证

本项目包含受 Meta Platform Technologies SDK License Agreement 约束的 Spatial SDK 样例材料。相关通知与上游许可证须保留。项目整体许可证仍待兼容性审查。
