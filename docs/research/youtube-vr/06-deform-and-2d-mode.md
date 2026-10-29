# 06 — 屏幕变形架构通用化 & “2D 模式”设计 逆向笔记

样本：`libyoutubevrjni.so`（arm64，IDA 13337）。回答两个问题。

## 一、弹幕 canvas 能否复用这套幕布变形？—— 能，而且本来就该这么设计

逆向证据：lullaby 把「屏幕形状」做成**挂在实体上的通用变形机制**，不是视频专属：
- `lull::DeformSystem`（`third_party/lullaby/lullaby/systems/deform/deform_system.cc`）：
  `ApplyDeform(Entity, const Deformer*)` / `SetDeformationFunction(Entity)`；
  组件 `DeformerDef`（变形器）+ `DeformedDef`（被变形实体）。任何带 mesh 的实体挂了 Deformer 就会被变形。
  日志里还有 `A deformed entity ... has non deformed parent. It will not deform.` —— **变形挂在 mesh 实体（或其变形父节点）上**。
- 视频屏形状是**可替换的投影 mesh**：
  - `VideoManager_nativeSetProjectionMesh(..., eye)`：建一个 80 字节投影对象（meshType `<3` = 左/右眼/单目）赋给视频实体；
  - `VideoManager_nativeSetEquirectProjectionMesh(..., eye)`：equirectangular（360°）投影；
  - 2D 曲面屏 = 柱面 quad mesh；2D 平面屏 = 平面 mesh；360/180 = equirect/VR180 mesh。**同一视频实体，只换 mesh。**

### 对 ViriViri 的落地结论
弹幕要随屏变形，**不需要自己再算一套弯曲**，关键是「让弹幕和视频走同一层变形」：
1. **首选——弹幕渲染进视频同一个 SurfaceTexture/纹理层**：视频 + 弹幕都画到同一张纹理，这张纹理贴到曲面 mesh 上，弹幕天然跟随弯曲（YouTube 的 imp 面板就是「View → SurfaceTexture → 任意 mesh」模型，见 03 笔记）。
   → 在我们架构里：弹幕 overlay 若是一个 Spatial `Panel`（Compose 弹幕层），就把它放在与视频**同一曲面 mesh/同一 QuadEntity**上，而不是一个独立平面 Panel。
2. **次选——两套实体共用同一 Deformer/同一顶点变换**：若弹幕是独立 mesh/独立纹理，给它挂**同一个柱面变形器、相同半径/张角参数**（参数集中在 `WorkbenchLayoutConfig`），并保证两者宽高比/UV 对齐，否则曲面边缘弹幕会错位。
3. 抽象建议：做一个 `CurvedMeshBuilder(rows, cols, radius, arcAngle)`（柱面投影公式见 01 笔记），视频 quad 和弹幕层都引用它产出的 mesh；曲率只有一个数据源，视频/弹幕/将来的字幕永远同步变形。
- 反例（要避免）：弹幕用独立平面 Panel 浮在曲面视频前方——边缘会穿帮、不贴合。

## 二、YouTube VR 的 non-immersive 模式（2026-10-30 修订）

**旧结论已撤回：YouTube VR 并非只有沉浸模式。** 本轮通过 Manifest、Panel2 Activity 的 `inflate → setContentView` 调用及专用 XML 布局，确认其存在系统窗口中的 Android View UI。

历史版本曾将普通视频投影、空间纹理面板和系统 2D 窗口混为一谈；该推断不能继续作为架构依据。视频是否平面，与 Activity 是否沉浸是不同维度。

- [07 — hybrid 入口与证据边界](07-hybrid-panel-mode.md)：模式入口和显式 Activity 切换。
- [09 — non-immersive 布局分析](09-nonimmersive-layout.md)：本轮优先研究的浏览壳、播放器、右侧互动区、尺寸、点击/滚动和输入法。

本文件第一节的曲面/变形研究属于沉浸渲染历史资料，本轮未重新验证，也不据此规定 2D 窗口使用 mesh 或 Deformer。

## 合规：仅记录架构思路与参数维度，独立实现。
