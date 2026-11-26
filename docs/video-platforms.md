# 视频平台接入与启动配置

本阶段实现的是**编译期适配器 + 打包配置选择**：推荐、搜索、详情、播放源和弹幕通过同一中立接口进入现有应用。它不是下载脚本式插件，也不是主题／组件 renderer；不能仅用 YAML 接入一个尚未实现协议的平台。

## 1. 真实入口

```text
ViriViriApplication
  -> BuiltInPlatforms.load(打包 JSON, BuildConfig.DEBUG)
     -> PlatformConfigurationLoader -> PlatformRegistry（只调用选中的工厂）
        -> PlatformAppServices（VideoPlatform + 可选 B站 legacy 服务工厂）
           -> ViriViriAppState -> PlatformContentSession
              |-> 推荐 / 搜索 / 详情 / 相关视频 / 作者浏览
              |-> PlaybackSource -> PlatformMediaSourceFactory -> 原 PlayerSession
              `-> DanmakuDataSource -> DanmakuStreamSource -> 各自 Canvas runtime
```

入口见 [Application](../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt)、[注册 composition](../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt)、[内容会话](../app/src/main/java/com/m0e_n00b/viriviri/PlatformContentSession.kt)。2D／沉浸式仍共享同一个播放器，平台适配器不创建 Surface、Spatial 实体或第二个播放器。

## 2. 如何选择平台

正式默认值在 [platform.json](../app/src/main/assets/platforms/platform.json)：

```json
{"schemaVersion":1,"platform":"bilibili"}
```

开发构建可在 `app/src/debug/assets/platforms/platform.json` 新建同路径覆盖文件：

```json
{"schemaVersion":1,"platform":"fake"}
```

然后在 Windows 运行：

```powershell
.\scripts\build-windows-debug.ps1
```

配置打包进 APK，变更后需重新构建并在下一次进程启动时读取；**没有运行时热切换、远程下载配置或应用内平台编辑器**。安装或启动 APK 需要当前回合的明确授权。恢复默认时删除自行创建的 debug 覆盖文件，再重新构建。

[配置加载器](../app/src/main/java/com/m0e_n00b/viriviri/PlatformConfiguration.kt) 最多读 4 KiB、严格 UTF-8，只接受 `schemaVersion` 整数 1 和 `platform` 字符串。重复／未知字段、错误类型、坏编码、额外内容、未知平台、缺失文件及工厂初始化失败均进入明确的不可用状态；**不会回退 B 站**。配置不接受 endpoint、Cookie、请求头、类名或反射入口。

[注册表](../app/src/main/java/com/m0e_n00b/viriviri/PlatformRegistry.kt) 保存惰性工厂并验证返回平台身份。默认 debug 仍选择 B 站；Fake 只有 debug 注册，release 即便写入 `fake` 也只会显示不可用，不会初始化 B 站。

## 3. 新适配器需要实现什么

1. 实现 [VideoPlatform](../app/src/main/java/com/m0e_n00b/viriviri/VideoPlatform.kt)，声明稳定平台 ID、显示名称与能力；HTTP、签名、DTO、分页编码留在适配器内。
2. 返回 [中立内容模型](../app/src/main/java/com/m0e_n00b/viriviri/VideoModels.kt)。视频／分集和作者身份分别为 `MediaIdentity(platformId, videoId, partId)`、`CreatorIdentity(platformId, creatorId)`；ID 是不透明字符串，不要求 BV 或数字 CID/UID。
3. 将分页信息放进 `VideoPage` 游标，通用 state 不解析页码或 B 站 `fresh_idx`。短页或空页仍可带下一游标；`nextCursor == null` 才是平台正常终页。通用列表拒绝重复／已访问游标；无新增身份但游标前进时仅暂停自动预取，保留显式继续入口，请求失败也只由用户显式重试。
4. 把语义搜索筛选映射为平台参数；把 `PlaybackQuality` 当作偏好映射，不把 B 站 `qn` 暴露给通用 UI。
5. 返回 [PlaybackSource](../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSource.kt)：当前支持单个 progressive 媒体或独立视频／音频 progressive 合并。新增 HLS、DRM 等格式仍需明确扩展媒体工厂，本阶段未实现。
6. 提供绑定单个媒体身份的 [DanmakuDataSource](../app/src/main/java/com/m0e_n00b/viriviri/DanmakuSource.kt)。时间单位毫秒，窗口半开且对齐，时长 100 ms–1 小时；源的创建不做网络 I/O。协议解析与分片编号由适配器处理。
7. 把工厂加入 [BuiltInPlatforms](../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt)，新增该适配器契约测试，然后用打包配置选择。现有接口覆盖的能力不需要修改通用 state、UI 或弹幕 runtime。

`Recommendation.contentId`／`authorUid` 仍是可选的 **B 站兼容元数据**，新平台不必提供。旧构造器的 B 站默认 platformId 仅为兼容；新适配器必须显式填自己的 `platformId`。已知分集／作者使用不透明 ID；整视频或无公开作者时 `partId`／`creatorId` 可为 null，不能从 legacy 元数据推导。内容会话会拒绝跨平台返回值。

## 4. 能力降级与账号边界

账号、评论、点赞、投币、收藏、关注的现有 B 站实现经 [可选 legacy 服务](../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt) 保留，并非已完成的通用账号协议。未支持的平台不会构造 B 站账号控制器、读取其会话 Vault 或触发恢复登录；UI 入口与执行命令都要经过能力准入。

公开作者浏览使用独立可选接口，不等于当前登录用户。图片服务从所选平台取得公开请求头，不再无条件注入 B 站 Referer；API 账号 Cookie 不得传播到图片或媒体 CDN。推荐／搜索列表、详情／相关与弹幕窗口区分错误／不支持和成功空结果，不能返回“成功”假装完成未知能力。热词沿用旧 best-effort 策略，失败保留默认／上次建议词；B 站推荐 feed 与作者投稿保留旧的非对象行跳过策略，严格行 schema 校验本轮覆盖搜索／相关。

作者投稿由 [UserProfileController](../app/src/main/java/com/m0e_n00b/viriviri/UserProfile.kt) 保存本地展示页和不透明游标，最多缓存三个作者、每作者五个 30 条页面和 128 个游标书签。重复游标／已保存书签内的回环在提交前失败，合法上翻复用原相邻游标；短页或空页带新游标仍可由用户继续。失败／暂停时可重试原页，也可独立“重新加载第一页”；旧窗口保留到首页重载成功后才替换并清除旧书签。已释放历史不支持无限回环检测，回看入口会提示重新从首页加载。

## 5. 离线验收平台

[FakeVideoPlatform](../app/src/main/java/com/m0e_n00b/viriviri/FakeVideoPlatform.kt) 是开发夹具，不是某个真实网站：

- 全离线推荐、搜索、详情、分集、相关视频和弹幕；推荐故意用最多 2 条的短页，验证 UI 不靠页长猜分页结束。
- 视频 ID 如 `study:color-pair`，分集 ID 如 `panel:ember`，与 BV／数字 CID 无关。
- 两个原创动态图案 [warm.mp4](../app/src/debug/assets/platforms/warm.mp4)、[cool.mp4](../app/src/debug/assets/platforms/cool.mp4)，各 12 秒，320×180、12fps、AVC Baseline、yuv420p；没有音轨，不能用它们证明音频合并播放。
- 弹幕窗口 10 秒，不使用 B 站 6 分钟分片；片长可跨越 10 秒边界。
- 没有账号、互动、作者主页能力，也不设置网络封面或认证头。

[生成脚本](../scripts/generate-platform-fixture.py) 使用显式传入的本机 ffmpeg 生成素材。编码工具不打包进应用；视频为原创几何图案。软件解码检查只能证明样本可被桌面解码器解析，不能证明 Quest 硬件解码或头显画面正确。

## 6. 验证边界

验收应覆盖**实际 Application 使用的加载器／注册 composition／内容会话**，而非只测试一个未接线的 Fake 类：有效和损坏配置、未选中工厂调用数为零、Fake 到详情／分集／播放／弹幕、跨平台同 raw ID、旧请求／旧分集拒绝、重复游标停止、无新增页自动暂停但显式继续，以及 B 站原协议参数。

播放源／详情／相关视频以及作者资料／投稿的阻塞协议操作由 `awaitPlatformOperation` 在应用 scope 的 IO worker 执行，调用方最多等待 45 秒；超时或新选择取消会丢弃结果，不把任意阻塞适配器已被强制终止当作保证。可响应线程中断的工作会取消，不能响应的 I/O 可能稍后结束，但迟到描述不会构造／替换媒体 source，旧作者／窗口／投稿请求也不能提交到当前状态。弹幕以已应用媒体身份与代次准入，解析中或失败后不把新媒体弹幕绑定到旧视频时钟。JVM 回归覆盖不可中断阻塞夹具、取消与迟到结果边界，不替代 Android 主线程或头显实际播放验证；没有专门的作者资料阻塞超时真机用例。

本阶段不接真实抖音／AcFun，不实现通用账号动作协议、主题 YAML renderer、动态组件工厂或热切换。Windows JVM 测试和 APK 构建与真实平台联网、登录互动、头显安装及实际播放是不同层的证据；未执行的部分不能写成已验证。
