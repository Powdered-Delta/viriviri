# 已确认的任务提交计划

用户已回复“同意提交”，仅授权下列两个 work commits／任务 hunks。基线 HEAD `ffe2dd7d99d824d5a17ec8d964510f4f69e8de42`，分支 `codex/independent-input-panel`；执行前 index 为空，不把原有 WIP 静默包含进来。

运行时提交已创建：`dac2859e92e2a55b6efd7de7c929c1b58838c980`；62 paths，tree `65d1d016c3f25cd848c669017896231e5f9f0ecf`。三份混合 Kotlin 仅提取平台差异，干净 HEAD + 仅平台候选在 Windows 独立执行五模块 511 tests／0 failures／0 errors／0 skipped 和 Debug APK 构建通过；106 项任务全部执行。文档为第二组提交；不 amend／push，不归档、不创建额外 bookkeeping commit。实际验证与工作区保留边界见[验收记录](<verification.md>)。

## 1. 推荐分组

本阶段跨 provider／app／UI／stream 的接口必须同时落盘才是完整切片，因此运行时代码与其回归作为一个 work commit，文档作为第二个；不拆成暂时不能编译的半接线提交。

### `feat(platforms): add platform-neutral content and danmaku slice`

**新增契约／适配／选择／工厂：**

- [VideoModels](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoModels.kt>)、[VideoPlatform](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoPlatform.kt>)、[PlaybackSource](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackSource.kt>)、[BilibiliVideoPlatform](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliVideoPlatform.kt>)、[BilibiliVideoContext](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliVideoContext.kt>)。
- [PlatformConfiguration](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformConfiguration.kt>)、[PlatformRegistry](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformRegistry.kt>)、[BuiltInPlatforms](<../../../app/src/main/java/com/m0e_n00b/viriviri/BuiltInPlatforms.kt>)、[PlatformAppServices](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformAppServices.kt>)、[PlatformContentSession](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformContentSession.kt>)、[PlatformMediaSourceFactory](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlatformMediaSourceFactory.kt>)、[FakeVideoPlatform](<../../../app/src/main/java/com/m0e_n00b/viriviri/FakeVideoPlatform.kt>)、[DanmakuSource](<../../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuSource.kt>)。
- [默认平台配置](<../../../app/src/main/assets/platforms/platform.json>)、[warm fixture](<../../../app/src/debug/assets/platforms/warm.mp4>)、[cool fixture](<../../../app/src/debug/assets/platforms/cool.mp4>)、[fixture README](<../../../app/src/debug/assets/platforms/README.md>)、[生成脚本](<../../../scripts/generate-platform-fixture.py>)。

**已有生产文件的本任务修改：**

- [BilibiliPlaybackProvider](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliPlaybackProvider.kt>)、[BilibiliDanmakuProto](<../../../app/src/main/java/com/m0e_n00b/viriviri/BilibiliDanmakuProto.kt>)、[DanmakuRuntime](<../../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuRuntime.kt>)、[DanmakuOverlay](<../../../app/src/main/java/com/m0e_n00b/viriviri/DanmakuOverlay.kt>)、[PlaybackQuality](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackQuality.kt>)、[PlaybackResolutionOutcome](<../../../app/src/main/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcome.kt>)、[RecommendationPagination](<../../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationPagination.kt>)、[VideoContext](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoContext.kt>)、[VideoListFilter](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoListFilter.kt>)。
- [ViriViriApplication](<../../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt>)、[ViriViriAppState（混合，仅任务 hunks）](<../../../app/src/main/java/com/m0e_n00b/viriviri/ViriViriAppState.kt>)、[RecommendationUi（混合，仅任务 hunks）](<../../../app/src/main/java/com/m0e_n00b/viriviri/RecommendationUi.kt>)、[SpatialVideoSampleActivity（混合，仅任务 hunks）](<../../../app/src/main/java/com/m0e_n00b/viriviri/SpatialVideoSampleActivity.kt>)。
- [UserProfile](<../../../app/src/main/java/com/m0e_n00b/viriviri/UserProfile.kt>)、[UserProfileScreen](<../../../app/src/main/java/com/m0e_n00b/viriviri/UserProfileScreen.kt>)、[AccountScreen](<../../../app/src/main/java/com/m0e_n00b/viriviri/AccountScreen.kt>)、[EngagementEntry](<../../../app/src/main/java/com/m0e_n00b/viriviri/EngagementEntry.kt>)、[EngagementScreen](<../../../app/src/main/java/com/m0e_n00b/viriviri/EngagementScreen.kt>)、[FollowButton](<../../../app/src/main/java/com/m0e_n00b/viriviri/FollowButton.kt>)、[ImmersiveLeftPanel](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveLeftPanel.kt>)、[ImmersiveRightPanel](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveRightPanel.kt>)、[MRPanel](<../../../app/src/main/java/com/m0e_n00b/viriviri/MRPanel.kt>)、[PancakeActivity](<../../../app/src/main/java/com/m0e_n00b/viriviri/PancakeActivity.kt>)。
- [AvatarImageLoader](<../../../app/src/main/java/com/m0e_n00b/viriviri/AvatarImageLoader.kt>)、[ThumbnailRepository](<../../../app/src/main/java/com/m0e_n00b/viriviri/ThumbnailRepository.kt>)、[ImageViewerController](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImageViewerController.kt>)、[VideoDescription](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoDescription.kt>)、[VideoMetadata](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoMetadata.kt>)、[VideoRichContent](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichContent.kt>)、[VideoRichText](<../../../app/src/main/java/com/m0e_n00b/viriviri/VideoRichText.kt>)。

**回归测试：**

- [PlatformContractTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlatformContractTest.kt>)、[PlatformConfigurationTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlatformConfigurationTest.kt>)、[PlatformRegistryTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlatformRegistryTest.kt>)、[FakePlatformIntegrationTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/FakePlatformIntegrationTest.kt>)、[PlatformAppServicesTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlatformAppServicesTest.kt>)、[PlatformContentSessionTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlatformContentSessionTest.kt>)、[DanmakuStreamSourceTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/DanmakuStreamSourceTest.kt>)、[UserProfileControllerTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/UserProfileControllerTest.kt>)。
- [BilibiliDanmakuProtoTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/BilibiliDanmakuProtoTest.kt>)、[DanmakuCanvasRuntimeTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/DanmakuCanvasRuntimeTest.kt>)、[PlaybackResolutionOutcomeTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/PlaybackResolutionOutcomeTest.kt>)、[RecommendationPaginationTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/RecommendationPaginationTest.kt>)、[VideoContextTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/VideoContextTest.kt>)、[VideoListFilterTest](<../../../app/src/test/java/com/m0e_n00b/viriviri/VideoListFilterTest.kt>)。

### `docs(platforms): document startup configuration and verification boundaries`

- [README](<../../../README.md>)、[平台接入](<../../../docs/video-platforms.md>)、[应用组件手册（混合，仅任务 hunks）](<../../../docs/components/app.md>)、[UI 术语（混合，仅任务 hunks）](<../../../docs/ui-structure-and-terminology.md>)、[平台规范](<../../spec/frontend/video-platforms.md>)、[B 站规范](<../../spec/frontend/bilibili-recommendation-playback.md>)、[规范索引（混合，仅平台行）](<../../spec/frontend/index.md>)。
- [任务 PRD](<prd.md>)、[接口说明](<info.md>)、[implement context](<implement.jsonl>)、[check context](<check.jsonl>)、[最终验收](<verification.md>)、[任务元数据](<task.json>)和本提交计划；本次不归档、不写 archive／journal commit。
- 不提交 task `tmp`、encoder、APK、历史基线副本或构建产物。提交前复核元数据里的未提交状态与 actual commits，避免把旧哈希写成任务 commit。

## 2. 混合 WIP 的处理条件

六处混合文件以任务开始的 dirty baseline 为参照：三份 Kotlin、两份文档、规范索引。保留原输入台／空间改动，但它们**不在上述平台提交授权范围内**。

选择性 staging 仍需重新审查实际 index diff。某些平台接口 hunks 与输入台 WIP 可能在同一上下文中相邻；不能用整文件 `git add` 代替 hunk 隔离。如果隔离后的提交依赖未提交的用户新文件而不能独立编译，停止提交并明确列出依赖，请用户决定先提交既有输入台 WIP或改为手工提交，不能擅自扩大授权，也不回退工作区。

## 3. 明确排除的既有改动

**原有输入／空间／约定（按初始 dirty snapshot）：**

- [AGENTS](<../../../AGENTS.md>)、[组件 pitfalls](<../../spec/frontend/component-change-pitfalls.md>)、[组件 guidelines](<../../spec/frontend/component-guidelines.md>)、[看板状态](<../../../.dsh-kanban.json>)（本任务后续仅更新四张任务卡，仍不混入 runtime commit）。
- [Main.scene](<../../../app/scenes/Composition/Main.scene>)、[AnalogMediaStageTuningSystem](<../../../app/src/main/java/com/m0e_n00b/viriviri/AnalogMediaStageTuningSystem.kt>)、[AppInputConsole](<../../../app/src/main/java/com/m0e_n00b/viriviri/AppInputConsole.kt>)、[AppInputController](<../../../app/src/main/java/com/m0e_n00b/viriviri/AppInputController.kt>)、[AppInputField](<../../../app/src/main/java/com/m0e_n00b/viriviri/AppInputField.kt>)、[ImmersiveInputMethodPanel](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputMethodPanel.kt>)、[PointerInfoSystem](<../../../app/src/main/java/com/m0e_n00b/viriviri/PointerInfoSystem.kt>)、[WorkbenchLayoutConfig](<../../../app/src/main/java/com/m0e_n00b/viriviri/WorkbenchLayoutConfig.kt>)、[ids.xml](<../../../app/src/main/res/values/ids.xml>)、[空间坐标说明](<../../../docs/spatial-coordinates.md>)。
- 原有 `VideoStageGrabPersistenceSystem.kt` 删除保留、不恢复、不作为本任务删除提交。

**原有 untracked 输入／设计／工具与其他任务：**

- [ImmersiveInputGrabBar](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputGrabBar.kt>)、[ImmersiveInputPanelHost](<../../../app/src/main/java/com/m0e_n00b/viriviri/ImmersiveInputPanelHost.kt>)、[InputPanelDeformer](<../../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelDeformer.kt>)、[InputPanelDistanceProfile](<../../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelDistanceProfile.kt>)、[InputPanelPlacementSession](<../../../app/src/main/java/com/m0e_n00b/viriviri/InputPanelPlacementSession.kt>)、[NonFocusableToolPanelWindow](<../../../app/src/main/java/com/m0e_n00b/viriviri/NonFocusableToolPanelWindow.kt>)、[SpatialManipulation](<../../../app/src/main/java/com/m0e_n00b/viriviri/SpatialManipulation.kt>)。
- 未识别的主题设计、空间规范、旧任务／journal／agent helpers、Trellis 本机配置、Quest probe 工具、临时文件和 artifacts 均不包含；不对这些目录 `git add -A` 或递归 stage。

具体路径以提交前的 `git status --porcelain` 为准；工作区可能被其他会话继续使用。本计划对“本任务 hunks”的确认不授权任何后来出现的其他改动。

## 4. 一次确认

- **同意**：只按上面两个逻辑 work commits／任务 hunks 选择性 staging；依赖检查不通过则停下，不 amend／push。工作提交完成后可再运行 `/finish-work`，归档及 journal 属后续独立步骤。
- **手工**：保留全部文件不提交，用户自行处理混合 WIP。不继续自动给第二轮分组。
