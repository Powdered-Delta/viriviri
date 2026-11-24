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

`worldPoseOf()` 按 TransformParent 链合成姿态；当前舞台尺寸烘入 shape，层的原生 scale 保持单位值。
若今后引入非单位父级 scale，必须扩展该契约，不能假装 Pose 已包含 scale。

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
有效半径 rEffective=r0×s，载体局部 Z=(base−r0)×s，平面时为 base×s。
原生 panel scale 保持 1，父级世界位置不乘倍率；控制与保存使用未缩放半径。
见[规格 §5](playback-stage-rendering-spec.md#5-坐标与曲率契约)，实机漂移仍待验收。
不能把“有调用补偿方法”表述为“已经正确实现整组缩放”。

保持的是 **曲面中央点**，不是每一个边缘点；改变曲率时边缘会按圆弧移动。
`SURFACE_ANCHOR_OFFSET_SIGN=-1` 是上述原点关系的结果，不是调试旋钮。
半径变化时从 authored base 绝对重算；不要累加，也不要根据画面症状试着改成 +1。

## 5. 开孔与视频分别采用哪一种原点

用户确认上一版弯曲方向正确，但开孔中心仍随曲率漂移。292 组日志及只读 Inspector 表明，
有效半径、mesh 边界和 ECS 补偿均已更新，父链无额外 Scale；这不是最终渲染姿态读数。

当前实现将两种原点分开：

| 对象 | 网格中心局部 Z | 载体局部 Z | 半径变化影响 |
| --- | --- | --- | --- |
| compositor 视频载体 | +r（只保留 bounds，不写颜色/深度） | base-r | 继续现有视频补偿 |
| `PlaybackStageAperture` 开孔 | 0 | base | 只改变弧边，中心不使用半径抵消 |

`createPlaybackStageApertureMesh` 使用表面中心坐标 r*(cos(theta)-1)，边缘方向保持 local -Z。
独立动态开孔实体与视频实体同属舞台根，不挂在视频的圆柱轴载体下。
`PlaybackStagePanelRenderer` 用同一份布局和舞台世界姿态提交两者，宽高、有效半径都已包含倍率。
开孔的 baseLocalZ 已缩放；原生 scale 为 1。视频旧轴网格关闭颜色、深度写入，不再产生第二个孔。

`videoTextureCrop` 仍为 `Crop.NONE`；4:3／竖屏完整帧和全舞台弹幕保持原有契约。
这项结构修正消除开孔的半径级平移，不能被描述为已测得或修复了一个 SDK 内部 bug。

## 6. 证据与验证边界

- 用户已确认旧共享载体版弯曲方向正确，中心漂移未通过；表面原点版尚待实机验收。
- `SpatialCoordinateContractTest` 执行实际 SDK Pose/Quaternion；`PlaybackStageApertureMeshTest`
  检查表面原点的实际生成顶点，覆盖旋转父节点、倍率、比例及平面切换。
- apertureLocalBounds 是原生 mesh 局部边界；submittedWorldZ 仅为提交值，不能直接相加。
- Inspector 读数为操作后的 ECS 组件，不是 GPU／compositor readback。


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
控制器 trigger／握柄及原生手势位移提案由 `SpatialManipulationSystem` 统一经过轴、范围和最终校验。`InputPanelDeformer` 在呼出、拖拽及释放时计算朝向、倾角、子面板缩放和 collider；宿主管理显示及呼出请求。松手后不再采样头部驱动形态。静态尺寸和偏移由 MSE 场景提供。详见[组件说明书](spatial-interaction-components.md)。
空间键盘的射线指示点沿命中面法线偏移 0.003m。构建为 Spatial SDK 0.13.2 的指示点绘制加入按命中面板选择偏移的逻辑。各条射线分别应用，抓手和其他面板使用 SDK 原有偏移，点击仍使用 SDK 的原始命中点。

输入台不拥有视频 Surface；键盘头部提供系统键盘入口，搜索和评论的只读预览由原字段提供。搜索显式进入时初始化并重摆一次，保留搜索文字和有效手动高度。

实体、注册和命中归属见 [UI 结构与术语](ui-structure-and-terminology.md#56-input_method_panel--近场输入台)。
目标架构见 [沉浸式 UI 架构](immersive-ui-low-code-architecture.md)，
原型边界见 [Workbench 原型](prototypes/workbench/README.md)。首版用户实机反馈过远；本轮近场联动尚待实机验收。
