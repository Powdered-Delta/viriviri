# Spatial 坐标、圆柱原点与视觉定位

本文件以项目锁定的 **Spatial SDK 0.13.2** 为准，核验日期 2026-10-20。
结论分别来自实际 SDK 数学类运行结果、JNI/原生实现和项目调用链；不以“看起来向前”推断坐标符号。
历史版本把 API 空间和 OpenXR 空间混为一个右手系，并把 `-Z forward` 解释为模型法线；该解释已撤回。

## 1. 项目使用的 Kotlin/API 世界空间

直接运行 SDK 中的数学类得到：

```text
Pose().forward()              = (0, 0, +1)
Pose().right()                = (+1, 0, 0)
Vector3.Forward               = (0, 0, +1)
Vector3.Up                    = (0, +1, 0)
Quaternion(0, 90, 0) * forward = (+1, 0, 0)
```

因此，初始朝向、面向项目默认幕布时，**API +X 向右、+Y 向上、+Z 向前**。
对应站立手势：右臂向右平举是 +X，头顶是 +Y，左手前指是 +Z。
这是 API 的方向约定；不能把它直接称为 OpenXR 的右手坐标约定。
世界轴固定，不会随用户转头改变；重新定位参考空间时应重新确认用户与世界的关系。

项目使用 LOCAL_FLOOR，以地面为高度参考；view origin 配置为 `(0,0,0,0)`。
初始工作台锚点的 API 世界 Z 为 +2 米。用户抓取移动后，不能继续把“幕布正前方”当成固定世界 +Z。
布局的当前数值与实体层级见 [UI 结构](ui-structure-and-terminology.md)，不要在本文件复制易过时的 rail 坐标。

## 2. 幕布/舞台局部空间

舞台局部点通过父级姿态变换到 API 世界空间：

```text
p_world = T_workbench * T_stage * p_stage
```

初始舞台没有额外旋转，所以轴向与 API 世界空间相同，仅原点不同。
此时 local -Z 从位于 +Z 侧的幕布指向观看者，local +Z 远离观看者。
这并不意味着世界 +Z 与局部 +Z 符号相反。
抓取旋转舞台后，必须乘父级姿态；不能直接在世界 Z 上加减局部补偿。

`worldPoseOf()` 按 TransformParent 链合成姿态。舞台父链保持单位倍率；原生面板内部的
局部网格或合成层缩放不属于这条 ECS 姿态链。两条倍率的区别见 §5.1。

## 3. API 到原生渲染/OpenXR 的转换

SDK 0.13.2 的原生实现存在明确的 Z 反射：

```text
F = diag(1, 1, -1)
p_native = F * p_api
R_native = F * R_api * F
```

SceneObjectSetPosition 在提交原生 transform 时翻转位置 Z；网格上传也翻转顶点 Z 和法线 Z。
二者必须一起转换，不能只给 compositor 或只给开孔额外翻一次。
原生/OpenXR 的 -Z forward 与 API 的 +Z forward 在这条边界上对应。
`setPosition`、`setRotationQuat` 等 Kotlin 接口接受 API 空间值，调用者不要手工再翻符号。

官方 architecture 页写的是 +X right、+Y up、-Z forward；该表述不能直接覆盖锁定版本的 Kotlin
`Pose.forward()` 实测结果，更不能借“screen 指模型法线”强行消除差异。

## 4. 原生圆柱与现成的视觉位置补偿

SDK 的圆柱轴在 carrier 原点。原生 makeCylinderSurface 的参数展开，在 API 网格空间可写成：

```text
theta = arcX / radius
p_api = (radius * sin(theta), y, radius * cos(theta))
p_native = (radius * sin(theta), y, -radius * cos(theta))
```

中央点 theta=0 的 **API 局部 Z=+radius**；原生局部 Z=-radius。
边缘相对中央点的 API Z 差为 `radius * (cos(theta) - 1)`，即向 local -Z 卷曲。
不能用平面中心原点的自建网格去替代轴原点圆柱而不补偿这个差别。

项目现有方法是 `PlaybackStageCurvature.entityLocalZForSurface(baseLocalZ)`：

```text
Flat:     carrierLocalZ = baseLocalZ
Cylinder: carrierLocalZ = baseLocalZ - radius
中央点:   carrierLocalZ + radius = baseLocalZ
```

上述 base−radius 使用同一有效米制空间。整组缩放已烘入宽高、半径和层间距：
有效半径 rEffective=r0×s，SDK 轴载体局部 Z=(base−r0)×s，平面时为 base×s。
视频与开孔使用最终形状；文字网格使用同一有效半径，但以表面为原点，不向轴移动。
父级世界位置不乘倍率；控制与保存使用未缩放半径。见[规格 §5](playback-stage-rendering-spec.md#5-坐标与曲率契约)。

保持的是 **曲面中央点**，不是每一个边缘点；改变曲率时边缘会按圆弧移动。
`SURFACE_ANCHOR_OFFSET_SIGN=-1` 是上述原点关系的结果，不是调试旋钮。
半径变化时从 authored base 绝对重算；不要累加，也不要根据画面症状试着改成 +1。

## 5. 正式视频、开孔及弹幕的原点

正式路径用 SDK 默认 OPAQUE 视频开孔与视频合成层，两者共享按源比例适配的最终形状和视频载体。两个场景的幕布弹幕与字幕共用全舞台透明渲染网格，使用相同的有效半径，不经过视频开孔。下表的 base 和 r 均为最终米制参数。

| 对象 | 曲面中央点的网格局部 Z | 曲面载体局部 Z | 平面载体局部 Z |
| --- | --- | --- | --- |
| 视频及同载体 SDK 开孔 | +r | base−r | base |
| 两场景幕布字幕和弹幕颜色网格 | 0 | base | base |
| 两场景压暗层 | +r | base−r | base |

文字和视频共享几何参数，但文字宽度按完整舞台提交，视频宽高按片源适配。世界位置由 ECS 父链推导，深度间距按幕布整体缩放。视频以 Crop.NONE 采样完整画面。详见[正式播放显示实现](production-stage-rendering.md)。

### 5.1 等比缩放时的 Z 偏移复发（2026-11-27）

本节记录已撤回的等比缩放候选及其原生倍率调查。现行实现见 §5.2。

**触发条件：** 调整幕布大小时，两个场景都曾出现可见视频被开孔裁切，曲面下视频还会前后移动。
上一候选对原面板分别替换 SDK 开孔网格、更新现有合成层。即使 Kotlin 配置和日志一致，头显也报告开孔没有跟上；
没有 GPU 回读证据表明是哪个原生提交先失效。固定大小只改曲率、新建曲面立刻偏移是独立用例。

**原生倍率核对（SDK 0.13.2）：** `PanelSceneObject.setScale` 向网格和合成层各写一次。
`GraphicsHSR::SceneObjectSetScale` 调 `AetherEntity::setObjectScale`，网格通过 `AetherMeshComponent::calculateFinalTransform`
把它乘到网格变换；它不是 `AetherEntity::getObjectTransform` 返回的世界倍率。
后者由 ECS 世界变换和 `GraphicsHSR::setTransforms` 施加的 footprint 决定。
`AetherQuadLayer::buildLayerPresentation` 的宽高等于初建宽高乘合成层局部倍率再乘世界倍率。
`AetherCylinderLayer::buildLayerPresentation` 的半径只乘世界倍率，不乘合成层局部倍率。
因此把普通 `PanelSceneObject.setScale` 直接等同于世界倍率并据此断定上一包半径乘了两次，不成立。
即便将 `SceneLayer.setScale` 复位，非单位世界倍率与最终圆柱半径同时使用仍会重复缩放。

设 `r0` 为原始半径，`s0` 为初建舞台倍率，`s` 为当前倍率，`q = s/s0`，`baseZ` 为当前表面基准 Z：

```text
最终半径 r = r0 * s
开孔实际半径 = (r0 * s0) * q = r
视频实际半径 = r * WorldScaleX = r （WorldScaleX = 1）
轴原点 Z = baseZ - r
视频与开孔的中央点 Z = (baseZ - r) + r = baseZ
```

该候选用 `setScale(q)` 缩放原 SDK 开孔，曲面则另写合成层最终半径；形状变化会替换解码 Surface。
即使各参数按公式一致，旧包仍在实机复现文字变平、漂移和暂停帧前进。这里验证的是倍率归属，不是原生提交失败的定位。

### 5.2 当前实现约束（2026-11-27）

```text
SDK 视频与开孔：Z = (videoBase - r) + r * cos(theta)
文字网格：      Z = textBase + r * (cos(theta) - 1)
theta = arcX / r
```

非零曲率下两式在同一弧长位置只差固定的层间距；平面两者直接使用各自的 base。
不能向表面原点的文字网格再施加 `base−r`，否则任何滞留的平网格也会随半径整层位移。
`PlaybackStagePanelRenderer` 用同一 `PanelShape` 创建视频开孔与合成层，单独保留解码 `PanelSurface`。
两场景的曲面文字由 `updateStageDanmakuMesh` 原位上传顶点和完整 UV；不调用 `reshape()`。
禁止再加 ECS `Scale`、footprint、UV crop 或按症状调 `zIndex`、场景锚点、补偿符号。

**回归核对：** 从非 1 倍曲面进入，连续缩小、放大并往返平面；比较中央 Z、窄视频边缘与全舞台文字边界，
同时检查开孔命中和暂停画面。`ViriViriStage` 日志能核对已提交的半径与 Surface 标识，不能证明最终合成结果。
实机用例见[设备检查表](device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归)。

## 6. 证据与验证边界

- 历史共享载体版的用户反馈确认弯曲方向正确，中心漂移仍可复现。292 组日志及只读 Inspector 记录了该版本的半径、网格边界和 ECS 补偿。apertureLocalBounds 属于原生网格局部空间，submittedWorldZ 是世界坐标提交值，Inspector 读取的是 ECS 组件。这些数据无法直接还原 GPU 或合成器的最终姿态。
- 2026-10-21 独立开孔候选用表面中心原点，用户报告开孔不跟随曲率，文字和缩放仍错位。该独立开孔已弃用。候选与实机结果见[历史交接](playback-stage-handoff-2026-10-21.md)。
- `SpatialCoordinateContractTest` 执行 SDK Pose/Quaternion。`PlaybackStageOverlayGeometryTest` 检查同一竖屏片源在曲率与缩放变化时的 SDK 形状参数、视频输出身份，以及实际传给文字网格的顶点、UV 和绝对中心 Z。头显上的曲率联动、窄视频边缘和射线指示点仍待复测。


## 7. 独立输入台（2026-10-28）

`InputMethodAnchor` 不属于舞台父链。`ImmersiveInputPanelHost` 打开时取头部世界姿态，
将头部局部 +Z 投影到水平面得到单位方向 f；输入台中心为
(head.x + 0.42*f.x, H, head.z + 0.42*f.z)。缺失有效头部姿态或水平朝向时保持隐藏。
H 默认为 head.y - 0.25m（胸前默认位置，较首轮近场版上移 0.20m）；进程内仅保留手动高度，距当前默认不超过 0.40m 才复用。
重开不复用 X/Z/yaw；恢复默认清除高度并按当前朝向重摆。

距离 d 是键盘中心到头部投影的水平距离；0 表示身体近侧、低于眼睛的位置。
抓取过程中 d 限制在 0..0.75m，松手后位置、朝向、倾角与尺寸全部冻结，不随头部移动或左右查看键位而变化。
`InputPanelDistanceProfile` 用 smoothstep 连接各段：0..0.24m 水平；0.24..0.36m
从水平立起到 70°；0.36..0.50m 保持；0.50..0.75m 立起到 90° 并放大。
SDK pitch = 90° - 相对水平的倾角；yaw = atan2(panel.x-head.x, panel.z-head.z)，roll = 0。
仅呼出、拖拽及松手收尾时采样头部并更新朝向、倾角和尺寸；零水平距离保留最后有效 yaw。

场景键盘基础尺寸为 0.44 × 0.18469136m，保留原 UI 比例和栅格；最远宽度为 0.68m。
键盘局部偏移为零；双圆形按钮面板基础 0.10 × 0.036m、局部偏移 (0, -0.125, 0)。
根保持单位缩放；面板 Scale、条偏移和独立抓取 collider 同倍率更新，避免只缩视觉。
左圆形抓手中心 x=-0.032m，独立 collider 为 0.036 × 0.036 × 0.018m；右圆形复位不参与抓取。
控制器 trigger／握柄及原生手势位移提案由 `SpatialManipulationSystem` 统一经过轴、范围和最终校验。`InputPanelDeformer` 在呼出、拖拽及释放时计算朝向、倾角、子面板缩放和 collider；宿主管理显示及呼出请求。松手后不再采样头部驱动形态。静态尺寸和偏移由 MSE 场景提供。详见[输入组件生命周期](components/app.md#6-输入组件生命周期)。
空间键盘的射线指示点沿命中面法线偏移 0.003m。构建为 Spatial SDK 0.13.2 的指示点绘制加入按命中面板选择偏移的逻辑。各条射线分别应用。两场景的幕布使用第 5 节的应用指向反馈，抓手和其他面板沿用 SDK 偏移。

输入台不拥有视频 Surface；键盘头部提供系统键盘入口，搜索和评论的只读预览由原字段提供。搜索显式进入时初始化并重摆一次，保留搜索文字和有效手动高度。

实体、注册和命中归属见 [UI 结构与术语](ui-structure-and-terminology.md#56-input_method_panel--近场输入台)。
目标架构见 [沉浸式 UI 架构](immersive-ui-low-code-architecture.md)，
原型边界见 [Workbench 原型](prototypes/workbench/README.md)。首版用户实机反馈过远；本轮近场联动尚待实机验收。
