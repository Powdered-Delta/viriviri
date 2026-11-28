# 正式播放显示实现

2026-10-22：按用户要求以实验验收的 B 方案完全替换正式显示实现。
正式入口只有一套路径，不保留旧独立开孔、旧显示后端或构建切换器。
2026-10-23 的视频 reshape 候选实机失败。当前实现保留解码 Surface，
只按最终几何重建 SDK 视频开孔和合成层。幕布文字在原网格上更新顶点。
独立实验只保存在 codex/geometry-overlay-poc 分支，不打入当前包；原理验证提交为 `3a0a3fa`，
方案区别见 [geometry-overlay-poc.md](geometry-overlay-poc.md)。

维护入口：[组件与源码](components/app.md#71-生产舞台) ·
[常见故障与排查顺序](../.trellis/spec/frontend/component-change-pitfalls.md#37-playback-stage-regression-triage)。

## 运行链

```text
既有状态 / 视频尺寸
  -> PlaybackStageController（同一 PlaybackStageLayout）
  -> PlaybackStageGeometrySystem 请求主线程帧，33 ms 合并
  -> PlaybackStagePanelRenderer
     ├─ 视频：同一 PanelShape 生成开孔与合成层；共用 Activity 保留的 PanelSurface
     ├─ 幕布弹幕与字幕：在原 SceneMesh 上上传全舞台顶点；保留 Compose、Display 和 Surface
     ├─ 压暗层：保留 UI 输出，沿用 SDK reshape
     └─ 视频与压暗层用 SDK 圆柱轴原点；文字始终用幕布表面原点
```

视频使用 SDK 默认网格与合成层，不再生成第二个开孔，也不安装自定义视频 mesh creator。
同一最终视频几何不会重复创建；UI、深度或其他策略改变可以单独提交。
播放器、媒体数据、播放位置、真实弹幕数据订阅和既有 UI 回调保留。几何更新不绑定或解绑
解码 Surface，不 prepare、reload 或 seek。Activity 持有 SDK `PanelSurface`；释放前按身份解绑，
不单独 release Android Surface。

## 所有权和可见性

| 资源 | owner / parent | 可见性与输入 | 深度与输出 |
| --- | --- | --- | --- |
| 视频显示对象 | Activity 主线程登记、渲染器创建形状 / 现有舞台根 | 沿用画布 Visible，无点击监听。两场景的载体使用 LineTest 供 SDK 光标命中 | scaled base-radius；借用唯一媒体 Surface 的 swapchain |
| 弹幕面板 | 原 Compose 注册及几何提交 / 同一舞台根 | 首个完整几何提交后显示，NoCollision，内容由弹幕与字幕状态控制 | 载体始终在 scaled text base，不写深度；UI Surface 无媒体消费者 |
| 压暗层 | 现有画布可见性 owner / 舞台根 | 保持当前禁用/显示策略 | 原深度和材质策略 |
| 其他工作台 UI | 既有宿主及注册 | 保持现有输入/可见性 owner | 位置和合成层顺序不变；透明开孔在幕布文字后绘制 |

舞台字幕与弹幕共用该 Compose 输出。纹理预算固定 1280×720 dp @160，关闭玻璃。
驾驶舱与观影室的幕布文字都由 `createStageDanmakuMesh` 直接采样 Compose 纹理，使用预乘 alpha、写 RGBA、不写深度，不生成文字合成层或背板；亮度在 Compose 中处理。全宽文字与按比例适配的视频共享有效半径，视频保留自己的 SDK 开孔与媒体输出。竖屏时只按视频宽度定位 CC 字幕，不缩窄滚动弹幕区域。
切换场景按同一几何提交更新，不更换渲染模式。舱侧与头显弹幕继续各自挂载，不应用幕布形变。
ECS 父子链负责世界变换，不重复设置原生 world position/rotation。

### 两种绘制顺序

| 在哪里排序 | 当前默认配置（从后往前） |
| --- | --- |
| 合成层 `LayerConfig.zIndex` | 视频 1 → 压暗 2 → 工作台 4 → 图片查看器 5；幕布文字不参加 |
| 主场景 `PlaybackStageTransparency` | 压暗开孔 -3 → 幕布文字 -2 → 工作台和查看器开孔 -1 → SDK 原生射线反馈 0；视频开孔不参加这组透明排序 |

工作台仍使用 SDK 的透明开孔、混合和深度测试。此处只改变同类透明材质顺序，
不移动幕布或工作台、不改变命中，也不在展开工作台时隐藏弹幕。工作台开孔必须在幕布文字之后、
原生落点之前绘制。实机状态分别见 [COCKPIT-ORDER](device-acceptance.md#cockpit-order幕布文字与工作台遮挡) 和
[COCKPIT-POINTER](device-acceptance.md#cockpit-pointer工作台射线落点)。

### 舞台射线反馈

视频载体的 SDK 开孔和合成层使用同一最终宽高、有效半径和 Z 补偿，舞台父链保持单位缩放。指向反馈由 SDK 默认光标绘制。应用仍以完整舞台几何处理扳机和摇杆。复测见[射线命中排查](immersive-ray-hit-troubleshooting.md)。


## 失败和生命周期

登记失败会清理候选显示对象；下一帧可用同一个 `PanelSurface` 重试。
完整提交失败时隐藏弹幕，保持最新请求供后续帧重试。
几何输入命中只使用成功的 `appliedLayout`；失败、缺失资源或关闭时没有旧布局兜底。
关闭先设置终止状态并关闭控制器；`disposeProductionVideo` 按身份解绑输出、注销已登记的
场景对象，销毁形状和开孔后再销毁 `PanelSurface`；解绑失败不销毁输出。
成功后销毁动态视频 entity，取消回调；其他注册 UI 由既有 SDK 生命周期清理。
源尺寸/播放/新媒体回调继续通过既有数据链提交。弹幕入场由播放时间调度，入场后的飞行使用播放期间的单调实时时间。

同一请求如果切到舱侧、幕布、头盔和 2D 后均持续空白，查 `ViriViriDanmaku` 的窗口与尝试日志。当前窗口在普通重试耗尽后可再尝试两次。已开始的加载超过 45 秒后可在同一预算内替换，迟到结果按尝试身份丢弃。暂停、关闭弹幕和成功但为空的窗口不会触发恢复。文字错位随曲率或头位重复出现时，检查网格和合成开孔。

## 验证边界

历史 B 方案在独立 Cozy 实验中获得用户验收，关闭了弹幕场景网格的所有通道写入。
仅 alpha 写入改善了驾驶舱中的黑底，但实机反馈窄视频外的字形仍随头部位置裁切。
驾驶舱独立文字网格曾在 70% / 1.5 m 出现贴近视点的平面文字；之后两场景的共享文字合成层不再漂移，但用户在两个场景都复现了曲面裁字。
2026-11-28 用户确认上一轮幕布问题已修复，记录见 [COCKPIT-Z](device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归)。
同日，用户在头显上分别确认 Workbench 的弹幕遮挡和射线落点问题已修复。
这些反馈不等于所有正式入口用例（包含 2D/VR 往返）逐项验收。
Windows 构建使用 `scripts/build-windows-debug.ps1`，没有后端选择参数。


打包核验必须检查 APK 只有正式 VR launcher（SpatialVideoSampleActivity），
不含 GeometryExperimentActivity、伪弹幕/字幕代码、实验视频或独立实验场景资源。
避免将“APK 已包含正式代码”误认为“用户实际打开的是正式入口”。

缩放滑条松手或摇杆调节结束时，立即消费最新完整几何。33 ms 是调度目标间隔，
连续调节仍需测量显示对象重建耗时。`ViriViriStage` 记录所提交的几何、网格及 Surface 标识，
不代表 GPU 完成或头显最终显示。正式 APK 沿用构建脚本的 app-debug.apk 名称。

弹幕基础字号为 38px、描边 4px，测量和绘制共用参数。绘制只使用容器上部 85%，
滚动、顶部固定、底部固定弹幕都遵守同一边界，底部 15% 保持透明，预留字幕。
这是像素排布约束，不改变空间容器形状、材质写入策略或视频几何更新。

## 暂停时调节幕布

Media3 1.4.1 更换 Surface 会重置首帧状态，允许暂停时输出下一帧。
此前只对等比缩放保留输出，单独改半径或改变画幅仍会解绑并重绑。现在调节尺寸、曲率、
平面／曲面和显示比例都只更新显示对象。视频的两个原生形状由同一 SDK `PanelShape` 创建，
不使用额外开孔、不走现有视频对象的 reshape，不改世界倍率或裁切。回归时应在头显核对
真实画面帧，不只看进度条。具体约束见[坐标说明 §5](spatial-coordinates.md#5-正式视频开孔及弹幕的原点)。

详细失败过程、实机表现、证据边界及后续验收条件见
[视频 reshape 失败记录](video-reshape-failure-2026-10-23.md)。

头显需分别核对暂停缩放保持同一帧、播放中缩放不中断，以及平面和曲面的缩放同步。
后续检查项统一记录为 [PLAYBACK-001](playback-known-issues.md)。
