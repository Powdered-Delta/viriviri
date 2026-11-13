# 平台中立纵向切片：最终验收记录

记录日期：2026-11-13。初始验收工作区为 `D:\Workspace\unity\viriviri`，Windows／JDK 17；当时基于 HEAD `ffe2dd7`（构建显示 `ffe2dd7d`）及任务开始前已有的用户工作区改动。用户随后明确“同意提交”；仅平台候选的独立验证及实际运行时提交见第 6 节。未安装／启动 APK、未操作设备或真实账号。

## 1. 已交付边界

- [平台契约](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoPlatform.kt>)和[中立模型](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoModels.kt>)覆盖推荐／搜索、详情／分集／相关、公开作者资料、播放源及弹幕。完整平台／视频／分集身份用于去重、缓存与旧请求拒绝。
- [Application](<../../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt>)接入同一[注册 composition](<../../../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt>)／严格配置选择；仅调用选中的工厂。坏配置明确不可用，不回退 B 站；进程内不热切换。
- [内容会话](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformContentSession.kt>)及 UI／命令双重能力准入真实接入。B 站账号／互动为[可选 legacy 服务](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt>)，Fake 不初始化其账号、Vault 或恢复会话。
- [播放源](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSource.kt>)是纯描述；[Media3 工厂](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformMediaSourceFactory.kt>)复用原播放器／Surface 所有权，支持本地 asset。没有新增 Spatial 实体、播放器或视频 Surface。
- [通用弹幕窗口](<../../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuSource.kt>)和[运行时](<../../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRuntime.kt>)不依赖 CID、seg.so、protobuf 或六分钟；B 站翻译留在[适配器](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliVideoPlatform.kt>)，Fake 使用十秒窗口和非数字分集 ID。
- [分页 reducer](<../../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationPagination.kt>)拒绝游标回环；有新游标但无新身份时暂停自动追加，保留显式继续；失败须显式重试。
- [阻塞期限 helper／已应用弹幕准入](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcome.kt>)用于播放／详情／相关及作者资料／投稿。不可中断 worker 不能拖延 45 秒等待期限；迟到描述不能构造媒体 source。弹幕使用已交给播放器的身份和代次，pending／failed intent 不借旧视频时钟。
- [作者控制器](<../../../app/src/main/java/com/m0e_n00b/viriviri/UserProfile.kt>)保留三作者／五个 30 条页面／128 游标书签，拒绝已保留书签内回环，提供独立首页恢复；恢复成功前保留原窗口，旧宿主／窗口／请求不能提交。
- [B 站 provider](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliPlaybackProvider.kt>)精确验证 API 状态，nav 仅接受 0／-101；search／related 必需数组内非对象行失败，不发布有效前缀。[生产 protobuf 严格解析](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliDanmakuProto.kt>)对坏尾部整体失败并进入有界重试，旧 tolerant 入口保留。推荐 feed／作者投稿旧跳过行行为及热词 best-effort 没有扩大改动。

## 2. Windows 执行证据

### app 回归（修正后重新执行）

```powershell
$env:JAVA_HOME = 'D:\Program Files\Java\jdk-17'
.\gradlew.bat --no-daemon --no-configuration-cache --console=plain :app:testDebugUnitTest
```

- job `pwsh-fcee27a4766d48c3`：exit 0，`BUILD SUCCESSFUL in 57s`。
- [最终 app JVM 日志](<tmp/jvm-final.log>)；实际 app XML 为 51 suites、337 tests、0 failures、0 errors、0 skipped。
- 前一次 app run 的唯一失败为协程 await 后要求同一异常引用；协程 stack-trace recovery 可复制异常。已将该测试改为验证同类型／消息／公开错误语义，成功返回值 identity 保留；blocking／timeout／cancel／不可中断 worker／late-result 断言未放宽。独立 reviewer 复核了[修正测试](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcomeTest.kt#L95-L109>)。

### 最终全模块测试 + Debug APK

```powershell
.\scripts\build-windows-debug.ps1 -JavaHome 'D:\Program Files\Java\jdk-17'
```

- job `pwsh-ad7437e8eb8f4e6e`：exit 0，`BUILD SUCCESSFUL in 54s`。
- [完整构建日志](<tmp/windows-build-final.log>)明确列出五模块测试和 `:app:assembleDebug`，未使用 `-SkipTests`；最终构建多数测试 task 为 `UP-TO-DATE`，不是声称本次重新执行全部测试。app 的最终修正版本已由上一独立 run 实际重跑。

| 模块 | Suites | Tests | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| app | 51 | 337 | 0 | 0 | 0 |
| playback-stage-core | 2 | 25 | 0 | 0 | 0 |
| spatial-workbench-core | 18 | 138 | 0 | 0 | 0 |
| input-method-engine | 1 | 3 | 0 | 0 | 0 |
| spatial-workbench-compose | 5 | 8 | 0 | 0 | 0 |
| 合计 | 77 | 511 | 0 | 0 | 0 |

统计来自五模块当前 `TEST-*.xml`，不是从成功通知猜测计数。

### 静态与素材检查

- `git diff --check`：构建前、最终生产 freeze 后及收尾文档核对均 exit 0；index 为空，HEAD 保持 `ffe2dd7d99d824d5a17ec8d964510f4f69e8de42`，没有提交。
- [组件边界脚本](<../../../scripts/verify-component-boundary.ps1>)：exit 0，3 条已有非致命 portability debt，位于 [SearchComponents:52–53](<../../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SearchComponents.kt#L52-L53>) 和 [WorkbenchPanelAtoms:30](<../../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/WorkbenchPanelAtoms.kt#L30>)，未把它们写成新增错误或 KMP 已完成。
- [夹具生成脚本](<../../../scripts/generate-platform-fixture.py>)的 `--verify-only` 已用显式本机 ffmpeg 执行通过：两段各 12 秒／144 帧／320×180／12fps／AVC Baseline／yuv420p，桌面完整解码通过，原素材哈希未改变；无音轨，不证明合并音频播放。

## 3. 最终 APK 核验

[app-debug.apk](<../../../app/build/outputs/apk/debug/app-debug.apk>)：236,143,819 bytes；SHA-256：

```text
31F2DE3484147318A7A1566CF72DC0C381CAD0C6468462DDF7DA16556C7B6B7C
```

直接读取 ZIP 核验：

- 包内 `assets/platforms/platform.json` 精确选择 `{"schemaVersion":1,"platform":"bilibili"}`；未随包设置 Fake override。
- `assets/platforms/warm.mp4`：26,220 bytes，SHA-256 `acd0dce8bc3fd3dd1f9334f66f7bb2a9efc71230f94cc64c4a50752f5d77590a`。
- `assets/platforms/cool.mp4`：25,557 bytes，SHA-256 `c180fddd343a6ad5ccee6bb5950631ff72a5b47f982227590c352631abb37efe`。
- 两项与[debug 源素材](<../../../app/src/debug/assets/platforms/README.md>)逐字节一致；未打包 encoder／exe／wheel／baseline backup／任务构建日志。
- 构建和 ZIP 核验不是安装、启动、解码或头显画面验收。没有重命名或复制 APK。

## 4. 独立审查与工作区保留

- provider／stream／app／configuration 初始实现进行了交叉只读 review；真实发现继续修复，不用后续成功构建掩盖初次问题。
- `platform-final-check` 对分页、blocking deadline、已应用弹幕代次、严格协议、作者恢复及测试语义修正给出 no actionable findings；其结果仅为静态证据，测试／APK 执行属于 Lead。
- 最终三份混合 Kotlin 对照指定 dirty baseline 完成：初始 [patch:882–1243](<baseline.patch#L882-L1243>)、[1295–1347](<baseline.patch#L1295-L1347>)与 task-local backups，而非干净 HEAD。原 inputRequestId／单次 claim／完整 editor/controller、RESUMED input effect、统一 empty dismiss、scene-authored input anchors／操控／工具窗／输出生命周期保留。未恢复旧 runtime input panel 或已删除 grab persistence system；该检查不覆盖其他用户 dirty 文件或实际设备输入。
- 两份混合文档对照保存在[组件文档比较](<tmp/baseline-app-doc-final.diff>)及[UI 文档比较](<tmp/baseline-ui-doc-final.diff>)；这些是收尾部分前的审查 snapshot，最终仅追加专项证据／creator恢复／deadline／平台签名，不重写空间或输入台章节。Lead已完整读取对照；最终 `platform-doc-check` 独立核对限定文档／直接接口及日志/XML，最后两项文档发现（任务目录根链接、重复游标矩阵措辞）已修复并复读关闭。
- 文档行尾均为 LF／无 BOM；[验收记录](<verification.md>)和[提交计划](<commit-plan.md>)全部本地链接实际存在，任务 JSON 语法核验通过。该检查只覆盖新增任务文档，不把全仓旧文档一并宣称为无错链。
- 初始大量无关 dirty／untracked 保留，未 reset／checkout／clean、未 stage-all，未提交／amend／push。逻辑提交计划须单次征得用户确认；混合文件须从初始 dirty baseline 隔离本任务 hunks，不能将输入台或空间 WIP 静默装入平台 commit。

## 5. 明确未验证／未实现

- Android Application 实际启动、AppState Android main-thread 行为、Compose 双宿主 resumed／scroll 和 Quest 解码／渲染／实际播放未执行；JVM 的 loader/session/stream/canvas 路径与源码接线不能代替实机。
- 真实 B 站 HTTP／网关／Android org.json 兼容性、登录、互动没有联调，不绕过权限／风控。
- 作者资料单独 blocking-timeout／late-reopen 没有专门运行用例；helper 和实际调用接线有静态审查，投稿 pause／late-result 有控制器回归。128-bookmark 外历史不承诺无限游标回环检测。
- 未接真实抖音／AcFun，未实现通用账号动作、主题 YAML renderer、动态组件工厂、运行中热切换、HLS／DRM 扩展。
- 未声明新 Spatial SDK 生命周期保证；保持既有唯一播放器／输出所有权。当前任务没有新 Meta API／manifest／scene／几何修改。

## 6. 用户确认后的隔离验证与工作提交

- 用户已明确回复“同意提交”，仅授权[提交计划](<commit-plan.md>)的运行时／回归及文档两组；没有授权原输入台／空间 WIP、额外归档、amend 或 push。
- 三份混合 Kotlin 以初始 dirty baseline 对照当前平台差异，再仅将与干净 HEAD 共有的行段映射入候选。原输入台的 `claimSearchInputRequest` 与焦点 admission 上各一行平台 gate 留在未提交 WIP，避免为一行引入整条输入台依赖；候选仍保留外层 SEARCH UI 与执行命令能力门禁。原场景操控、键盘布局、宿主生命周期及 grab persistence 删除均不进入平台 commit。
- 独立只读 review 核对三份候选及 HEAD 旧输入／布局 API，未发现隔离或额外未授权依赖问题；此结论为静态审查，不代替下述执行。
- 完整底板用 `git archive` 导出基线 HEAD，仅覆盖 62 个已授权平台候选文件；不是将三份候选交换回 dirty tree，也没有复制原输入／空间 WIP。隔离目录为 `.tmp/platform-commit-verify-ffe2dd7d`，运行时 tree 为 `65d1d016c3f25cd848c669017896231e5f9f0ecf`。
- Windows 实际调用隔离目录的 `scripts/build-windows-debug.ps1 -JavaHome 'D:\Program Files\Java\jdk-17'`；job `pwsh-71f7a5b1c4ec4166` exit 0，`BUILD SUCCESSFUL in 3m 32s`，**106 actionable tasks: 106 executed**。五模块 XML 再次实际读取：77 suites／511 tests／0 failures／0 errors／0 skipped，其中 app 337。此次是全新隔离构建，不复用第 2 节 dirty-worktree 的 UP-TO-DATE 测试结果。
- 隔离构建 APK 为 186,493,621 bytes，SHA-256 `F693BA0B74243D7796B870916C615C2CBF8A5236D9D64CFACD3F2692968D0761`；Build SHA 仍显示基线 `ffe2dd7d`，因验证时工作提交尚未创建。默认 B 站配置及两段 debug 素材与包内字节逐一匹配。此候选 APK 没有覆盖第 3 节原工作区产物，没有复制／重命名、安装或启动；两者哈希不同不能互相替代。
- 运行时工作提交：`dac2859e92e2a55b6efd7de7c929c1b58838c980`，标题 `feat(platforms): add platform-neutral content and danmaku slice`；62 files／5,375 insertions／779 deletions，父提交为原基线。实际 index diff、路径集合和 committed tree 与上述候选 tree 完全一致。
- 文档作为第二个 `docs(platforms): document startup configuration and verification boundaries` 提交；两份混合手册和规范索引同样只提取平台差异，原输入／空间与索引 WIP 保留。本节只记录在创建文档提交前已发生的运行时 commit，文档自己的哈希不自引用。
- 源文件内容与提交前记录的哈希逐一核对；原工作区未 reset／checkout／clean，不 stage-all、不暂存原 grab persistence 删除。Git 的 CRLF normalization 提示是旧文件告警，不意味着它们进入这次提交。
- 详细日志、XML 汇总、候选 diff 与哈希 manifest 为本机工作区证据，位于 task `tmp/commit-isolation`，**明确不随提交分发**；本记录与[提交计划](<commit-plan.md>)记录了命令、tree、计数及产物哈希，fresh clone 不具备本机临时日志。第 2–4 节的 tmp／baseline 链接同样仅为历史本地证据，不宣称克隆后可访问。
