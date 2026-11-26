# 09 — YouTube VR 1.79.11 非沉浸布局：静态证据与 2D 设计建议

分析日期：2026-10-30。优先级按本轮要求调整为 **non-immersive 2D 窗口布局**；沉浸渲染、曲面和 Surface 交接暂缓。

交付是静态研究报告。未运行 YouTube VR、未抓取新截图、未验证真实摇杆；下文的结构图是资源与调用链的归纳，不是运行截图。

## 1. 结论与证据边界

**可以借鉴的是“浏览壳 + 独立播放展示状态 + 按需互动侧栏 + 临时弹层”，不是把沉浸式空间面板缩进一个平板窗口。**

| 结论 | 等级 | 依据 |
| --- | --- | --- |
| Panel2 的主 UI 使用 Android XML/View 容器 | observed-static | Activity 的 `inflate → setContentView → fqe.b`，后者实际 inflate 浏览和播放布局 |
| 浏览页有顶部栏、可展开左侧导航、分类区域、内容容器 | observed-static | `panel2_browse_ui_container`、`panel2_side_bar`；`fmc.s()` 切换导航宽度 |
| 播放壳有左侧一起看宿主、中央播放器、右侧互动宿主 | observed-static | 根布局约束；右侧宿主宽 456dp，初始锚点在根右边界外 |
| 视频空白处与显式播放按钮分别处理 | observed-static | `ak → flz(5) → fnd.s()`；`gqy` 单独注册按钮回调；`fnd.s()` 已对照反汇编 |
| 包含最大化和最小化播放展示 | observed-static | `fns` 分派到 `fnd/fnh`，两份专用 XML；小播放器声明 500×281dp |
| 物理摇杆的真实事件、右手映射和舒适性 | unverified | 本轮没有头显运行证据 |
| 右侧操作栏适合 ViriViri | proposal | 来自用户在参考会话中的偏好，不是 YouTube 原样布局 |

`observed-static` 只表示样本中可复核的声明、指令或调用关系；不表示该分支在特定设备、账号、远程配置下启用。`inferred` 是有依据的推断；`unverified/unknown` 表示尚未验证或无法确定；`proposal` 是我们的设计选择。

## 2. 输入、工具与复核入口

- APK：`temp/YouTube_1.79.11.apk`，103,854,592 字节。
- SHA-256：`326450e21c3da49a654bf56336d2ce377c476d9c34d2731debba9388d7721da6`。
- `aapt2 dump badging`：`com.google.android.apps.youtube.vr.oculus`，1.79.11 / 17911000，minSdk 26，targetSdk 32。
- `<apk-reverse checkout>` 已执行 `git pull --ff-only`：`068280a → 90d9bd3e5715e0fffd7a3ee1bcb0c22f51b15664`，更新后的提交日期为 2026-10-27。
- 使用该仓库的 `skills/apk-reverse/SKILL.md`、doctor、DEX 字符串脚本及 indexer-first 方法；另外使用 Android SDK build-tools 36.1.0 的 `aapt2` 和本地安装的 `droidasc 0.1.2.post3`。
- 研究了 APK 资源表、Manifest、84 份相关布局，以及按调用链定位的少量类；未进行整包 Java 导出。
- 原始 APK 与 `temp/ytvr_extract` 保持只读；生成内容位于 `temp/ytvr-static`、`temp/ytvr-*.java` 等临时文件。仓库只保留归纳报告与少量声明事实，不提交第三方完整反编译代码和素材。

可持久复核的事实见 [nonimmersive-layout.json](evidence/nonimmersive-layout.json)。其中保留资源 ID、APK 内 XML 路径、原 XML 行号、关键属性和资源别名的解析结果。

参考会话已用 `read_thread` 读取：`local/01a16ba6-456c-7a23-84b1-21aa939c4c33`（标题“penpot 连接器”）。本轮提取的需求是完整 2D 主界面、减少拖动、右侧操作入口、解决控制层唤出误触，以及应用内中文输入。旧会话中的安装授权、任务安排和工具建议仅作背景，不作为本轮执行指令。

## 3. 先区分三种“2D”

1. **本轮研究的 non-immersive**：`YouTubeVrPanel2Activity`，系统窗口中的 Android UI。
2. 普通平面视频内容：内容投影属性，与 Activity 是否沉浸是不同维度。
3. 空间中的纹理 UI 面板：可以来源于 Android View，但它不是系统 2D 窗口的同义词。

**observed-static：** Panel2 Manifest 同时声明多个启动类别，包括 `com.oculus.intent.category.2D`；不能仅凭某一个 category 推导所有入口行为。`gko.a/b` 有显式 Activity Intent 切换路径，并检查 hybrid 能力。`gko.a` 还在 Impress Activity 可用时选择该实现，否则选择旧的 VR Activity。

因此，旧笔记“所有模式切换均由 AndroidXR SplitEngine 完成”“点击视频必然进入沉浸”“两套 UI 容器随同一引擎迁移”等说法，没有被此次链路证明。SDK 类和 FSM 事件存在，不足以确定当前 Oculus 分支如何执行。

## 4. 窗口尺寸与布局壳

以下均为 **observed-static**，单位是资源 dp/sp，不是设备截图像素，也不是米。

| 项目 | 声明值 | 证据 |
| --- | --- | --- |
| Oculus 默认窗口 | 1024×576dp | Manifest `<layout>` 引用 `panel2_oculus_width/height` |
| 浏览根容器最小尺寸 | 900×634dp | `panel2_browse_ui_container` 的 `minWidth/minHeight` |
| 另一组默认资源 | 1024×720dp | `panel2_default_width/height`，本轮未证明其生效入口 |
| 窗口策略 | landscape、resizable、锁定宽高比元数据 | Panel2 Activity 的 Manifest |
| 顶部菜单栏 | 88dp 高 | 浏览 XML 的 `top_menu_bar` |
| 左侧导航 | 收起 48dp / 展开 182dp | 资源及 `fmc.s()`，动画声明 100ms 延迟、400ms 时长 |
| 搜索壳 | 456×48dp | `xr_search_bar_width/height`，高度解析到 `xr_spacing_12` |
| 导航 tab 高度 | 48dp | `panel_2_tab_bar_height` |
| 右侧互动宿主 | 456dp 宽 | 根 XML 的 `panel2_engagement_ui_holder` |
| 内层双区块面板 | 432dp 宽 | `panel2_watch_ui_two_section_panel`，不可与宿主混为一谈 |
| 图标按钮尺寸 token | 48×48dp；内部图形 24dp | `xr_button_icon_width/height/image_width` |
| 搜索筛选弹层 | 360×480dp；头部 72dp | `panel2_search_filter_panel` 及对应 dimen |
| 最小化播放器 | 500×281dp | `panel2_minimized_player_container` |
| 进度命中容器 | 46dp 高 | `panel2_player_controls` 的 `seekbar_container` |

**unknown：** 默认高度 576dp 低于浏览根的 minHeight 634dp。它们是不同声明层，不能自行解释成“实际窗口必为 634dp”，也不能据此断言底部一定裁切。需要测量实际窗口、density、View bounds 和系统 inset。资源名中的 `min` 不等于 Manifest 已声明窗口最小尺寸；此处 Manifest `<layout>` 只看到默认宽高。

### 浏览页

```text
panel2_browse_ui_container
├─ top_menu_bar                    高 88dp
│  ├─ menu / back / logo 或页面标题
│  ├─ top_menu_bar_search_container  456×48dp
│  └─ environment / cowatch / switch_mode 等入口（可隐藏）
├─ side_bar_container               左侧，48 ↔ 182dp
├─ nav_bar_container / sub_tabs_bar_fragment_holder
├─ ui_fragment_holder               内容区，从侧栏右侧开始
└─ suggestion / filter / environment 等临时宿主
```

**observed-static：** 侧栏 XML 声明搜索、首页、空间内容、Shorts、订阅、影视、个人等条目；部分初始为 GONE，不能把它们画成默认同时可见。主内容位于侧栏之后，顶部导航与二级分类独立于内容宿主。

**observed-static：** `panel2_compact_video_browse` 使用 16:9 缩略图容器，叠加时长、续播标记，下面是标题、作者、视频信息和更多操作。搜索 Fragment `fhk.ac()` 存在 3/4 span 的 GridLayoutManager 分支；**未追完整个首页数据渲染链，不能把这解释成首页恒定三列或四列，也不能认为 span 数就是视频卡片列数。**

### 播放页与临时区域

```text
youtube_vr_panel2_container / ConstraintLayout
├─ panel2_browse_ui_holder
├─ panel2_cowatch_ui_holder       左侧，wrap_content
├─ panel2_player_ui_holder        位于 cowatch 与 engagement 之间
│  └─ panel2_maximized_player_container
│     ├─ media_container
│     ├─ 字幕、广告提示、播放覆盖层等宿主
│     ├─ watchnext_entry_point
│     └─ panel2_player_controls
├─ rightGuideline                 初始 percent = 1
├─ panel2_engagement_ui_holder    在 guideline 右侧，宽 456dp
├─ panel2_mode_reel_player_fragment_container
└─ accounts/settings、popup 等独立宿主
```

**inferred：** 右侧互动区采用按需移入/展开的设计，而非始终占满右栏。依据是 XML 初始在根右边界之外，以及 `fnd` 中针对该宿主的 translation 和播放器 margin 处理。完整动画和缩放条件未追完，不能给出最终展开坐标或视频宽度比例。

**observed-static：** 播放控制 XML 分为上方标题/最小化/模式入口、中部音量/前后视频/快退/播放/快进/设置、底部预览与进度/时间。YouTube 此处的传输控制主要是横向排列；用户提出的右侧竖操作栏属于 ViriViri 的适配方向。

## 5. 点击、滚动与进度：能借鉴什么

### 5.1 空白点击不是播放按钮

**observed-static 调用链：**

```text
Panel2.onCreate → fqe.b(root)
  → fns.c / fnd.ak = inflate(panel2_maximized_player_container)
  → ak.setOnClickListener(flz(fnd, 5))
  → fnd.s()
     ├─ 优先处理已打开的临时控制 / 弹窗
     └─ 普通分支：控制层可见 → g()；否则 → p()

gqy.<init>
  → play/pause、seek、previous/next 等控件分别绑定 gpv 回调
```

`fnd.p/g` 通过可见性助手显示/隐藏控制 View；`fnd.s()` 的普通分支已用 `disassemble --method 's()V'` 对照。它也有其他状态和回调分支，所以不能把整个方法简化成“永远只切换控制层”。

**proposal：** ViriViri 将视频空白处定义为“唤出/收起控制”，暂停只由明确按钮触发。每次 pointer down/up 由一个状态机消费；唤出控制层的同一次点击不得继续落入新出现的暂停按钮。打开菜单时先关闭菜单或消费输入，再考虑背景动作。

### 5.2 AXIS_VSCROLL 不是已证实的物理摇杆支持

**observed-static：** Shorts 的 `fol → fnv → fol.aU(MotionEvent)` 检查：

- `source & 2`（pointer class）；
- action 为 8（ACTION_SCROLL）；
- axis 为 9（AXIS_VSCROLL）；
- 阈值的 float 位模式为 `1041865114`，即约 0.15；
- 使用 `bJ` 锁存，回到阈值内才复位；
- 指针落入特定互动区时返回，避免该区域滚动同时翻视频。

该方法已对照反汇编。**unverified：** Quest 系统是否、何时将某个物理摇杆转换成此类事件；哪只手；系统保留哪些操作；普通首页是否采取相同策略。Shorts 的方法不能推广成所有页面的全局输入模型。

**proposal：** 设计阶段将列表滚动、进度调整、音量调整、菜单、输入面板明确区分为不同输入归属。摇杆能力未验证前，为滚动、±10 秒、音量、分页保留可点击按钮。

### 5.3 进度有预览、提交、取消的分工

**observed-static：** `gqy` 给进度区域绑定 `gpy(...,2)`。该分支在 DOWN/MOVE 更新预览，在 UP 调用提交回调，在 CANCEL 清理预览状态。XML 含独立的预览帧、预览时间、进度背景/缓冲/当前位置/滑块。

**proposal：** 把这一语义转成少拖动操作：进入“进度调节”后，左右步进只更新预览；确认提交一次；返回、失焦或切页取消，恢复真实播放位置。持续输入需要独立的死区、连发和边界策略，不能照搬 Shorts 翻页的锁存逻辑。

## 6. 搜索和中文输入的边界

**observed-static：** 搜索 Fragment `fhk` 保存查询字符串和 EditText，注册文本变更、EditorAction、Touch 等处理，`aJ()` 委托 `gkq.c(EditText)`。后者有两个分支：

```text
boolean 为 true  → requestFocus + InputMethodManager.showSoftInput
boolean 为 false → SearchSystem 事件路径
构造器的 false 分支还初始化 GvrKeyboard 和内置输入配置
```

**unknown：** DI 的 `fiq.fY()` 将一个 Boolean 注入此参数；本轮没有追到它在所有 Panel2 入口上的取值。不能仅凭变量或方法命名宣称“Panel2 一定用系统键盘”。

**observed-static：** APK 同时打包 `assets/layouts/zh_cn_pinyin*.bin`、注音和仓颉等布局，并存在 VR 输入法代码。**unverified：** 这些资源在 non-immersive 页面是否可用、中文候选实际如何呈现、系统键盘是否支持当前用户需要的中文输入。

**proposal：** ViriViri 的应用内拼音面板仍是独立需求，不能用“参考包带中文布局”替代实现和验收。2D 原型需覆盖查询、未确认拼音、候选条、翻页、删除、中英文切换、显式提交；打开输入面板后由其独占导航，返回先取消组合，再退出面板。该建议不证明 YouTube 使用相同交互。

## 7. 给 ViriViri / Penpot 的具体布局方案

以下全部是 **proposal**，是本轮研究交给下一轮原型设计的输入，不代表已经修改原型或 Android UI。

### 7.1 浏览态

保留固定顶部搜索/返回区和可折叠主导航，内容仅设一个主要纵向滚动区。视频卡片采用稳定的 16:9 图像、标题/作者/时长分层。首页、搜索、订阅、历史共用壳；筛选和排序使用显式弹层，避免层层嵌套滚动。

主导航保持可发现；右手偏好优先用于**播放操作栏**，不必同时把所有导航搬到右边。不要把 YouTube 的左侧栏直接描述成右手操作的验证结果。

### 7.2 播放态

```text
┌────────────────────────────────────────────────────────────┐
│ 返回 / 当前标题                       搜索 / 模式入口       │
├─────────────────────────────┬───────────────────┬──────────┤
│                             │ 按需内容侧栏      │ 右侧操作 │
│          视频               │ 选集 / 简介 / 评论│ 播放暂停 │
│      字幕与弹幕叠加         │ / 推荐，单一区域  │ 前后视频 │
│                             │ 独立滚动          │ 音量设置 │
├─────────────────────────────┴───────────────────┴──────────┤
│ 当前时间  ───── 进度预览 ───── 总时长     -10s / +10s       │
└────────────────────────────────────────────────────────────┘
```

右侧操作栏提供稳定的大目标；内容侧栏按需展开。窄窗口中先将内容侧栏改为覆盖页或单页 tab，保留返回和播放控制；不要硬塞三列。该图不要求平时显示全部区域，也不要求三个区域各自创建播放器。

资源中的 456dp 右栏在 1024dp 窗口中约占 45%，不宜机械复刻。原型应根据视频剩余宽度选择折叠策略；至少覆盖宽窗口、1024×576、1024×720、接近 900dp 宽及更窄的窗口。这里是验证矩阵，不是从 APK 得到的响应式断点。

### 7.3 第一轮交互验收

| 场景 | 必须通过的结果 |
| --- | --- |
| 控制层隐藏时点击视频 | 只唤出控制，不暂停；事件只消费一次 |
| 指向/悬停 | 仅改变提示或焦点，不自动执行播放操作 |
| 右侧内容栏滚动 | 只滚动目标内容；不同时快进或切视频 |
| 打开设置/选集菜单 | 菜单独占确认与返回；关闭后恢复先前焦点 |
| 调进度后返回或失焦 | 取消预览，不提交 seek；确认只提交一次 |
| 中文拼音未确认 | Enter 先确认候选，后续显式操作才提交搜索 |
| 缩窄窗口 | 内容侧栏折叠、操作入口仍可见，视频保持比例 |
| 最小化后继续浏览 | 会话位置连续；不得引入第二个独立播放会话 |

真实设备后续还要验证 MotionEvent source/action/axis、物理键映射、系统保留操作、左右手、死区和连发、Hover/Touch 交错、失焦取消、可读性及疲劳。静态 APK 与平板模拟器均不能替代这些验证。

## 8. 对旧材料的修订

- [06](06-deform-and-2d-mode.md)：移除仍被保留为“初步判断”的“没有 2D 模式”段落；曲面研究继续作为沉浸部分的历史资料。
- [07](07-hybrid-panel-mode.md)：保留已证实的双入口和模式管理，撤回对 SplitEngine、统一容器迁移和强制切沉浸的过度推导。
- [08](08-surface-handoff.md)：本轮未复核 Surface 交接。不能把两份布局中出现 `media_container` 当成“同一 Surface 平滑迁移”的证明。
- [Youtube-VR-UX.md](../../Youtube-VR-UX.md)：是 ViriViri 的目标设计，不是 YouTube 的测量记录；其空间坐标、Canvas 和主题规则不直接作为 2D 布局事实。
- 本轮不修改“当前实现”术语文档，也不改变 Panel 注册、scene 或应用状态契约。

## 9. 复现命令与环境限制

在仓库根目录的 PowerShell 运行；工具路径可替换。所有操作均为本地静态读取。

```powershell
$py = (Get-Command python.exe -CommandType Application).Source
$aapt = Join-Path $env:ANDROID_HOME 'build-tools\36.1.0\aapt2.exe'
$apk = 'temp/YouTube_1.79.11.apk'
$env:PYTHONPATH = "$PWD/temp/ytvr-tools"
$env:PYTHONUTF8 = '1'
Get-FileHash $apk -Algorithm SHA256
& $aapt dump badging $apk
& $aapt dump xmltree $apk --file AndroidManifest.xml
& $aapt dump resources $apk
& $aapt dump xmltree $apk --file res/ZZ.xml  # 根宿主
& $aapt dump xmltree $apk --file res/JC.xml  # 浏览壳
& $aapt dump xmltree $apk --file res/Qq.xml  # 播放控制
& $py -m droidasc getclass $apk com.google.android.apps.youtube.vr.activities.YouTubeVrPanel2Activity
& $py -m droidasc getclass $apk fqe
& $py -m droidasc getclass $apk fmc
& $py -m droidasc getclass $apk gkq
& $py -m droidasc disassemble $apk fnd --method 's()V'
& $py -m droidasc disassemble $apk fol --method 'aU(Landroid/view/MotionEvent;)V'
```

首次使用索引工具可将 `droidasc==0.1.2.post3` 安装到 `temp/ytvr-tools`；重命名后的混淆类只适用于本报告指纹对应的 APK。资源路径来自表项，不应猜测其他版本路径。

doctor 报告确认基础静态 DEX 能力可用；最初缺少索引工具，安装后已实际完成类定位/读取/反汇编。doctor 的终端输出曾因 GBK 编码失败，它不构成目标 APK 的失败证据。未使用其设备状态结论评价头显。Meta 文档查询最初因沙箱 DNS 失败，随后在允许联网的执行环境中成功运行 `npx -y metavr docs search`。

Meta 官方的 [Android app 概览](https://developers.meta.com/vr/documentation/android-apps/horizon-os-apps/)、[Panel sizing](https://developers.meta.com/vr/essentials/horizon-os-panel-sizing/) 和 [Hybrid apps](https://developers.meta.com/vr/documentation/spatial-sdk/hybrid-apps-overview/) 用于平台概念核查；官方的一般能力不证明 YouTube 的具体实现，也不证明本机系统事件。检索日期为 2026-10-30。
