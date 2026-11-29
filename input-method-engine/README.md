# Offline app input

Documentation entry: [component catalogue](../docs/components/README.md),
[app input ownership](../docs/components/app.md) and
[shared UI parameters](../docs/components/shared-ui.md).

This Android library implements `InputEngine` from workbench-core. It contains
Wolvic-derived Pinyin lookup, the bundled base and domain SQLite databases, and
OpenWnn Japanese conversion. See [THIRD_PARTY.md](THIRD_PARTY.md) for pinned sources,
checksums and licenses. It has no Compose, Spatial SDK or speech dependency.

The app layer owns `AppInputController`, `AppInputField` and the existing
`AppInputConsole`. A field retains `TextFieldValue`; the controller's active
InputConnection is never stored in application UI state. Instantiate one
controller per app UI session and host the console once per active host.

For a credential form, keep values in its temporary owner and expose the
explicit system-IME action alongside each field:

```kotlin
val handle = remember { InputFieldHandle() }
var password by remember { mutableStateOf(TextFieldValue()) }
AppInputField(
    id = "login-password",
    value = password,
    onValueChange = { password = it },
    controller = appState.inputController,
    options = InputFieldOptions(InputFieldKind.PASSWORD),
    handle = handle,
    onEditorAction = onLogin,
)
SystemImeActionButton(
    onClick = handle::system,
    tint = CinemaPalette.DARK.composeColor(CinemaColorRole.SECONDARY_TEXT),
)
```

The example is composed in the app host; import InputFieldHandle, AppInputField,
InputFieldOptions and InputFieldKind from the app package, CinemaPalette and
CinemaColorRole from workbench-core, and SystemImeActionButton and composeColor
from workbench-compose. State, remember and TextFieldValue are Compose APIs.

Use unique field IDs and stable options for the lifetime of a mounted field.
EMAIL and NUMBER select direct English input; PASSWORD additionally masks text,
disables prediction and marks system input as non-learning. Use `singleLine =
false` and `ImeAction.None` for multiline fields. Host callbacks implement
Search, Next and Done. The action column provides backspace, the contextual
editor action, and collapse. Language switching commits the visible preedit before rotating.

Windows checks: `scripts/build-windows-debug.ps1` includes the core, engine,
Compose and application JVM tests. Android instrumentation sources exercise
real SQLite/JNI and Compose InputConnections; compile with
`:app:assembleDebugAndroidTest :input-method-engine:assembleDebugAndroidTest`.
Installing/running those APKs requires explicit device-operation authorization.

## 维护领域词表

完整流程、单独生成命令与候选优先级见[离线拼音词库补充指南](../docs/pinyin-lexicon.md)。

把 UTF-8 的 `.txt` 或 `.tsv` 加入 [lexicons](lexicons/)。每行一个词，第二列可用 Tab 指定无声调拼音，音节间用空格。支持 UTF-8 BOM、空行及以 `#` 开头的注释。参考 [B 站热梗样例](lexicons/bilibili-memes.sample.tsv) 和[视频常用词](lexicons/video.txt)。

Gradle 在打包各构建变体的 assets 前自动调用 PATH 中的 `uv`，首次运行需要可用的 Python 3.10+ 和 pypinyin 0.55.0（uv 可下载并缓存）。生成的 SQLite 及 SHA-256 随包离线分发。删除词条或源文件后重新构建即可更新词库。

单列词按整词自动注音。工具遇到多种无声调拼写、混合字符或无法注音的词，会列入 `build/reports/domain-dictionary/<variant>/review.tsv`，其余词照常生成。确认后补上拼音；同词有多个有效读音可各写一行。所有文件的显式读音优先于自动注音，重复的词和读音只保留一份。拼音中的 ü 输入为 v；显式列接受 ü 并转换为 v。

可在项目根目录运行生成器测试：

```powershell
uv run --no-project --with pypinyin==0.55.0 python -m unittest discover -s input-method-engine/tools
```

样例采集于 2026-11-24 [不烧心](https://www.bilibili.com/video/BV1Gan86xEK2/)、[下饭不烧心](https://www.bilibili.com/video/BV1qQst6BEcY/)、[胆子真是肥嘟嘟的](https://www.bilibili.com/video/BV1FXxS63Eer/)、[上半年热梗盘点](https://www.bilibili.com/video/BV1TDJE6SEdt/)。最后一行“字幕”用于验证和原库的同词合并。
