# 平台中立视频与弹幕适配 — 第一阶段

## 用户目标与边界
用户在源码审计后明确回复“可以，开工”，同意优先做平台中立接口和能力边界。交付一个完整纵向切片，而不是只增加接口或把 Bilibili 类改名。

验收：默认 B 站功能保持；新增/选择离线 Fake 平台只需 adapter + 注册/配置，不需在通用 AppState、列表 UI 或弹幕 runtime 增加平台分支。Fake 可推荐、搜索、查看详情、解析本地可播放媒体并按播放器时间加载弹幕；不发任何 B 站 API 请求、不初始化其凭据存储。不宣称真实抖音/AcFun 或真机验证。

## 范围
- 平台中立的视频/分集身份、搜索过滤、分页游标、播放源描述、内容/详情接口；B 站协议映射留在 adapter。
- 稳定 platformId + 不透明字符串视频/分集 ID，列表去重/异步请求/弹幕缓存使用完整身份。作者主页按可选能力实现；既有 B 站账号/互动仍是显式可选 legacy add-on，不伪装成已完成全平台账号框架。
- app 启动读取已打包的受限 JSON 平台配置，注册表只选择已编译实现。默认 bilibili；未知/损坏配置 fail closed，不能默默落回 B 站并发网络。配置选择为进程生命周期内不可变，不做运行中热切换。
- 平台 capabilities 控制详情/相关/弹幕/搜索/主页/账号/互动的调用及可见入口。只改 UI 隐藏不够，命令与网络入口也必须拒绝不支持的能力。
- 弹幕 runtime 接受通用时间窗 source；B 站 CID、seg.so、6 分钟和 1-based index 只在 B 站适配端出现。保留共享 source、每 canvas 独立调度、seek/预取/去重行为。
- Fake 明确是开发 fixture，默认关闭，提供本地可播放样片及非数字视频/分集身份、不同时间窗，覆盖不支持账号/互动的降级。
- 单元/契约测试、源码边界检查、Windows 完整构建、实际实现文档。

## 非目标
- 真实抖音/AcFun 网络协议与登录/互动适配。
- 通用主题/组件树 renderer、ThemeAction 执行器、YAML 引擎、远程代码插件。
- 新 Spatial 实体或 Surface/播放器生命周期改造。
- APK 安装、启动、设备写入、真实账号请求/互动写入。

## 验证清单
- 注册表默认、已知选择、未知 ID/版本/损坏 JSON 失败；应用真实启动调用同一选择入口。
- Fake 的列表→搜索/分页→详情/分集→播放源→弹幕时间窗调用全部走选中 provider，B 站 factory/legacy-services 计数为零。
- B 站请求参数/WBI/多 P/CID/质量映射不变；通用过滤不包含 B 站 order/qn 值。
- 不同平台相同原始 ID 不合并；同视频不同分集独立；旧请求不能覆盖新选择。
- 不同于 6 分钟的 source 能缓存、预取、seek；时间窗边界/异常/无弹幕/多 canvas 有测试。
- 不支持能力的按钮/命令不创建 B 站 controller，不读旧 session、不发 B 站请求。
- git diff --check；组件静态边界检查；.\scripts\build-windows-debug.ps1。构建/离线测试不能写成设备或外网 API 联调通过。

## 协作与保留现场
- 当前大量未提交改动为用户所有，尤其 ViriViriAppState、RecommendationUi、SpatialVideoSampleActivity 及输入面板；只在现有内容上局部编辑，不 reset/stage unrelated。
- Lead 负责计划/基线/审查/集成构建/文档，委派实现者按共享任务 write_scopes 修改。协议合同先固定并通知下游；不同实现者不得同时修改同一文件。
- 不改已有账号业务协议；相关旧任务限制真实账号请求仍保留，本任务仅用隔离 fake/transport 测试。
