# 实施接口与并行边界

## 平台 API（provider-adapter 先落盘并广播最终签名）
- VideoPlatform: descriptor(id/displayName/capabilities)、推荐/搜索分页、热搜、详情/相关、播放源描述、danmakuSource、图片请求头、可选作者资料。
- 中立分页使用不透明 cursor + page size，返回 items + nextCursor；UI 不再计算 B 站 fresh_idx/order。旧 B 站 provider 方法可保留为协议内部/兼容测试入口。
- PlaybackSource 是可单元测试的纯数据（progressive URI/headers/mime 或独立音视频合并），Android MediaSource 构建由唯一宿主 factory 完成，可复用已有 player，不给 UI 网络执行权。
- Recommendation 等共享模型从 BilibiliPlaybackProvider 文件移出。中立视频/分集 identity 为 platformId + opaque String；可以保留明确标记的可选 B 站互动元数据兼容现有 legacy 功能，但 fake 不依赖它们。避免为了本阶段重写账号协议。
- 平台能力采用显式枚举或布尔 DTO；不支持功能的调用要拒绝/跳过并给 truthful unavailable 状态，而不是 B 站 fallback。

## 弹幕 API（stream-runtime 拥有）
在 app 同包新增 DanmakuSource.kt：
```
internal interface DanmakuDataSource {
  val windowDurationMs: Long
  fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent>
}
```
另提供 EmptyDanmakuDataSource。契约为毫秒半开区间，正且有界 windowDurationMs（若需要限制在文档/require中明确），source 绑定一个 immutable media identity；在后台线程请求。B 站 adapter 内闭包惰性解析 CID，并把 start/window 映射 1-based seg.so；通用 runtime 不认识 CID 或 BilibiliDanmakuProto。DanmakuStreamSource 构造以 source 参数接入，保留 measure/executor 测试注入。owner 若需微调先通知 provider-adapter/app-integration。

## 配置/选择
配置使用 JSON，不添加 YAML 依赖。启动时唯一选定平台，默认打包配置选 bilibili。注册 factory 惰性执行，只创建选中的 platform；损坏/未知配置失败可诊断且不调用 B 站 fallback。Fake 为开发演示，默认关闭，离线本地小样片。独立 loader/registry 单元测试不需要 Android Context。

## B 站账号 legacy add-on
AppState/各 UI 保留 B 站账号及互动行为，但实例化必须可选且由 B 站 composition root 授权；fake 创建的服务集合没有 B 站会话/账号初始化。不可只 hidden UI 而仍 restore vault/init net。优先使用 nullable legacy-services + UI/命令 gate；若用适配 facade，不把 B 站 Geetest/Cookie 字段宣称为跨平台账号协议。

## 测试证据边界
源码静态测试可以约束主路径不依赖 B 站具体类，但不能单独替代行为测试。至少 registry/config→选中平台→recommend/search/details/source→不同时间窗弹幕走真实中立代码；B 站 factory/session 计数为0。播放器解码/真实网关/头显仍留人工验证，不制造通过结论。
