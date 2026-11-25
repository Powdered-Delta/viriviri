# 播放与导航主题 token 核对

下表记录基线 9519ba5b。当前接线见[迁移结果](#迁移结果)。

本次核对范围为沉浸顶栏、两种模式的详情与播放控件、搜索与账号入口。

| 区域 | 当前来源 | 尚存例外 |
| --- | --- | --- |
| 沉浸顶栏、返回视频、共享悬停提示 | WorkbenchPanelStyle 提供文字、前景和底色，MaterialTheme.shapes 提供圆角 | 图标按钮与头像尺寸仍在组件中定义。头像圆形和应用图标深色底属于资产形状或品牌颜色。 |
| 沉浸播放选择菜单 | 颜色来自 WorkbenchPanelStyle，圆角和字体来自 MaterialTheme | 菜单宽度、行高、透明度和选中态透明度仍为本地常量。 |
| 沉浸原生播放控制栏 | 设置齿轮使用 viriviri_popup_text | controls.xml 的音量、清晰度、倍速和时间等标签仍用 Android 白色。播放、搜索、音量等矢量图标仍有独立填色，toolbar_bg 的透明度和圆角也仍是资源常量。 |
| 2D 应用壳和播放页 | 常规图标采用 MaterialTheme.colors | PancakeActivity 的深色主题及窗口底色由本地色值定义。PancakeViewer 的中央播放键、盯帧按钮、弹层、错误颜色和预览仍有固定颜色。视频黑底和画面遮罩承担可读性功能。 |
| 搜索、账号与详情卡片 | 面板主要使用 WorkbenchPanelStyle 的颜色 | RecommendationUi 的筛选、搜索栏与结果条目，AccountScreen 的边框，ImmersiveRightPanel 的视频卡片，EngagementEntry 的投币弹窗，PancakeSeekThumbnail 的预览均有各自的圆角常量。 |

## 图标提示绑定

图标按钮共用 WorkbenchIconButton，头像和场景开关等自绘控件共用 WorkbenchIconHint。覆盖范围包括沉浸顶栏、2D 播放栏、两种模式的历史与资料页、筛选和搜索、图片查看器、评论、账号、键盘复位和消息关闭。观看历史使用常显的「本机」「云端」「本机 + 云端」标签标识来源。提示使用同一组颜色，在按钮边缘外显示，窗口不接收触摸或焦点。

原生 XML 播放栏仍使用 Android tooltipText。带可见标题的文本按钮、键帽和静态装饰保留各自语义。

## 迁移结果

- 2D Compose 根和沉浸的 Activity／ComposeView 面板使用同一 WorkbenchTheme。Select、空降、音量和盯帧继续使用各宿主的控制流程。共享工具组件读取活动主题，播放画面上的控制和字幕使用专门的媒体对比角色。
- 2D 中央播放键与沉浸 XML 播放键使用 mainColor。XML 在面板 setup 阶段设置 Drawable、tint、文字、进度条与工具栏圆角，播放／暂停图标继续由原生控件同步。Android tooltip 的呈现保持系统所有。
- 运行时核对包含亮／暗／竖屏视频、播放状态变化、选项语义、时间轴拖动及工具显示／退出。备选主题的构建与测试结果见[原生 UI 验收底表](theme-token-readiness-audit.md#实施核对)。
