<h1 align="center">
  <img src="app/src/main/res/drawable-nodpi/viriviri_app_icon.png" width="72" alt="ViriViri 应用图标"><br>
  ViriViri
</h1>

<p align="center">
  <strong>面向 Meta Quest 的 Bilibili 视频客户端</strong><br>
  在 Horizon OS 的 2D 窗口和沉浸式观影场景之间切换，继续使用同一个播放会话。
</p>

<p align="center">
  <a href="https://github.com/Powdered-Delta/viriviri/releases/latest"><strong>最新发布版（Latest Release）</strong></a>
</p>

<p align="center">
  <img src="docs/assets/cinema-workbench.svg" width="100%" alt="曲面幕布前的沉浸式工作台：中央浏览视频，两侧查看详情与列表，下方是播放控制"><br>
  <em>沉浸式观影室的工作台布局示意，非实机截图。</em>
</p>

<p align="center">
  <a href="#下载">下载</a> · <a href="#特色功能">特色功能</a> ·
  <a href="#路线图">路线图</a> · <a href="#开发文档">开发文档</a> · <a href="#参与贡献">参与贡献</a>
</p>

## 下载

- **ViriViri APK**：[最新发布版](https://github.com/Powdered-Delta/viriviri/releases/latest)的 **Assets** 是 `.apk` 下载位置，也可查看[全部 Releases](https://github.com/Powdered-Delta/viriviri/releases)。目前暂无公开 APK。
- **侧载工具**：[SideQuest 官网](https://sidequestvr.com/) · [ADB（Android SDK Platform-Tools）](https://developer.android.com/tools/releases/platform-tools)。适用于已具备侧载权限和安装环境的用户。

## 特色功能

### 沉浸式观影

- **观影室**：平时只看幕布；选片时呼出工作台，中央浏览视频，两侧查看详情、分 P、合集或相关推荐，下方控制播放。
- **驾驶舱**：从 Dock 打开常用面板，可开关跟随头显的刻线，并在舱侧纵深、幕布和头盔三种弹幕模式之间切换。
- **曲面幕布与 MR 透视**：抓取幕布调整位置、尺寸与曲率，分别调节场景亮度和画面亮度。也可开启透视，在真实房间里保留幕布与工作台。

### 盯帧

在 2D 或沉浸式播放器的「倍速」菜单打开「盯帧」，播放器会暂停在当前画面。可以向前或向后逐帧找画面，步长可选 1、5、15 或 30，单位可选帧或秒；如果片源不支持帧步进，但可以跳转，仍可按秒步进。

盯帧面板显示当前画面的时间戳。找到想保留的画面后，可选择是否带上可用的字幕和弹幕，将画面保存为 PNG 或通过系统分享。播放控件不会出现在截图中。

## 路线图

勾选项表示当前源码已实现；发布包包含的功能以对应的 Release 说明为准。

### 已完成

#### 播放与观影

- [x] **2D 与沉浸式切换**：两种模式共用同一个播放会话。
- [x] **播放控制**：快进、快退，调节倍速、清晰度和画面比例。
- [x] **进度预览与精确跳转**：拖动进度条预览画面，或输入时、分、秒跳到指定位置。
- [x] **分 P 与合集**：切换同一视频的分 P，或在合集中选片。
- [x] **字幕与弹幕**：选择可用字幕轨道，分别控制字幕和弹幕显隐。
- [x] **应用内小窗**：从 2D 播放页返回后，可边浏览边继续播放。
- [x] **播放偏好**：设置默认清晰度、比例、倍速、跳转步长、自动播放和续播。
- [x] **解码与播放信息**：可设解码偏好和游客尝试 1080p，在播放菜单查看实际视频轨道和解码器。

#### 浏览与互动

- [x] **视频发现**：浏览首页推荐与相关推荐，也可搜索和筛选视频。
- [x] **作者主页**：查看作者资料、浏览及搜索作者投稿。
- [x] **观看历史**：查看本机记录，登录后也可查看云端记录。同一视频的分 P 合并展示，保留最近观看的分 P 和进度。
- [x] **账号登录**：支持游客模式和单账号登录，可处理登录过程中的安全验证。
- [x] **视频互动**：登录后可点赞、投币、收藏。
- [x] **评论与回复**：浏览评论和回复，登录后可参与讨论。
- [x] **图片查看与导出**：查看评论原图与动图，保存原文件或通过系统分享。

#### 输入、外观与开发基础

- [x] **离线中文拼音**：内置输入台支持拼音组词和候选，可切换到系统键盘。
- [x] **自定义配色**：使用预设，或保存自己的配色方案。
- [x] **明暗主题切换**：在外观设置中选择，也可从沉浸式界面快速切换。
- [x] **[Spatial Workbench 组件库](docs/components/overview.md)**：封装页面骨架、详情区、媒体封面和输入控件，供 2D 和沉浸式界面复用。
- [x] **界面国际化（i18n）**：应用与共享组件维护中英文界面资源，已覆盖导航、播放设置与控件、搜索和输入等界面的常用文案。

### 待办

- [ ] **直播支持**：浏览直播内容，接入直播间和播放。
- [ ] **番剧支持**：在现有搜索结果基础上，接入剧集详情、选集和应用内播放。
- [ ] **专栏支持**：搜索并在应用内阅读专栏。
- [ ] **稍后再看与收藏夹浏览**：在「我的」中提供列表入口。
- [ ] **离线下载与本地播放**：支持清晰度选择、下载队列和存储管理。
- [ ] **社区空降助手**：展示进度条标记，支持手动跳过。
- [ ] **输入法词库完善**：扩充常用词、B 站专名及热词，优化候选排序。
- [ ] **日语输入入口**：完善内置键盘的语言切换，让日语输入更容易找到。
- [ ] **完善手势/触控相关逻辑**
- [ ] **多账号**：添加和切换多个 Bilibili 账号。
- [ ] **场景热加载与卸载**：按需加载场景，退出时释放其资源。

其他视频平台接入与技术规划见[基础设施路线图](docs/infrastructure-roadmap.md)。

## 开发文档

- [开发指南](docs/development.md)：Windows 环境、源码构建、场景导出、测试和常见问题。
- [场景开发与变更指南](docs/scene-development-guide.md)：场景搭建、Skybox、材质与亮度、HUD、位置和面板交互。
- [Spatial Workbench 组件库](docs/components/overview.md) · [组件目录](docs/components/README.md)：复用和新增组件或面板，查找源码、接口和常见踩坑。
- [离线拼音词库补充指南](docs/pinyin-lexicon.md)：词表格式、候选优先级、生成脚本与待审流程。
- [UI 结构与术语](docs/ui-structure-and-terminology.md) · [主题系统](docs/theme-token-readiness-audit.md#实施核对) · [视频平台适配](docs/video-platforms.md)

## 参与贡献

先[查找已有 Issue](https://github.com/Powdered-Delta/viriviri/issues)，没有对应记录再[使用模板新建 Issue](https://github.com/Powdered-Delta/viriviri/issues/new/choose)。提交代码前请阅读[贡献指南](CONTRIBUTING.md)，尽量在 PR 描述中关联对应 Issue；完整解决时可写 `Closes #123`。

## 致谢

- Meta Spatial SDK 团队提供 SpatialVideoSample 和 SDK 基础能力。
- [PiliPlus](https://github.com/bggRGjQaUbCoE/PiliPlus) 与 [BiliSail](https://github.com/CKopoer/BiliSail) 提供播放器设置和个人页的设计参考。
- [NewPipe](https://github.com/TeamNewPipe/NewPipe) 提供视频服务隔离的架构参考。
- YouTube VR 提供沉浸视频浏览与观看的产品参考。

## 许可证

本项目包含受 Meta Platform Technologies SDK License Agreement 约束的 Spatial SDK 样例材料。相关通知与上游许可证须保留。项目整体许可证仍待兼容性审查。
