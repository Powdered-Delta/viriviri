# 07 — 非沉浸（2D Panel）模式入口与证据边界

2026-10-30 修订；样本为 YouTube VR 1.79.11。详细尺寸、布局及输入分析以 [09 — non-immersive 布局](09-nonimmersive-layout.md) 和其中的样本 SHA-256 为准。

## 1. 已观察到的入口与宿主

以下是 **observed-static**，不表示本轮进行了头显运行验证。

| 对象 | 样本中的事实 |
| --- | --- |
| `YouTubeVrPanel2Activity` | Manifest 有 `com.oculus.intent.category.2D` 等多个启动类别；landscape、resizable；默认窗口声明 1024×576dp |
| `InternalYouTubeVrPanel2Activity` | 上述 Activity 的 alias |
| `YouTubeVrActivity` / `InternalYouTubeVrActivity` | 另有 VR Activity 及 alias；不能据此穷尽所有沉浸宿主 |
| `gko.a(Activity)` | 选择 Impress 内部 Activity（若存在）或旧 VR 内部 Activity，发送显式 Intent |
| `gko.b(Activity)` | 目标为 `InternalYouTubeVrPanel2Activity`，包含系统/设备分支 |
| `gko.e(Activity)` | 检查 hybrid 系统能力及其他条件 |

Panel2 的 `onCreate` 通过 `View.inflate(0x7f0e0351)`、`setContentView`、`fqe.b(root)` 建立 UI；后者实际创建 `panel2_browse_ui_container` 和 `panel2_maximized_player_container`。这里的 Android XML/View 宿主已有调用链依据，不再仅凭类名猜测，也没有证据将其归为 Compose。

`onCreate` 还包含恢复首选沉浸模式、首选状态未准备好时回到 Panel，以及 overlay launcher 防重入分支。因此，默认启动模式受入口和状态影响，不应概括成任何情况下固定一种模式。

## 2. 旧版本中需要撤回或降级的结论

| 旧说法 | 修订 |
| --- | --- |
| 没有非沉浸模式 | 已反证，见 Manifest 和实际 View inflate 链 |
| 看见 SplitEngine 类，就说明 Oculus Panel2 由 SplitEngine 驱动 | **unverified**：类存在不证明当前平台分支调用 |
| 点击任一视频会迁移到沉浸 | **unverified**：存在独立 Panel2 播放 XML/初始化链；自动切换条件需逐分支追踪 |
| `fsm_*_container` 证明两模式迁移同一套容器 | **unverified**：资源或事件名不能证明对象身份和运行生命周期 |
| 曲面事件证明系统 2D 模式就是曲率为零的同一 mesh | **unverified**：内容投影和宿主模式是不同维度 |
| 与 ViriViri 架构完全一致、同一 Surface 无缝交接 | **unverified**：需要对象/Surface 生命周期证据，不能用命名相似代替 |

APK 包含 AndroidXR/Impress 相关类和 FSM 事件这一历史发现可以保留为后续定位线索；本轮不将它升级为 Oculus 分支的执行结论。[08 — Surface 交接](08-surface-handoff.md) 属另一轮研究，本轮未复核。

## 3. 输入法不是“打包了就启用”

**observed-static：** 样本带 VR 输入法、拼音/注音/仓颉资源；`fhk → gkq` 则存在系统 `InputMethodManager` 与内置 SearchSystem/VR 键盘两条路径。实际分支由注入 Boolean 决定，其在所有 Panel2 入口的取值尚未追完。

**unverified：** 内置中文键盘在 non-immersive 页面上的可用性。ViriViri 的应用内拼音输入仍需独立实现和验收，不能从资源存在推导完成。

## 4. 可借鉴的原则

以下是 **proposal**：将宿主切换、播放会话、界面展示和内容投影分开；用显式状态管理输入归属。不要把 YouTube 的私有引擎名、容器名或生命周期直接套入 Meta Spatial SDK。

本轮只交付 2D 静态研究，不修改应用、不安装或启动 APK、不验证真实摇杆、不推进沉浸渲染。
