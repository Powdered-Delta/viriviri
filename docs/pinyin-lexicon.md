# 离线拼音词库补充指南

视频常用词、作品或创作者专名、B 站热梗，可以补到[领域词表目录](../input-method-engine/lexicons/)。这些词随应用构建打包，供内置中文拼音输入使用。基础词库 `google_pinyin.db` 保持不变，系统输入法也不受影响。

## 编辑词表

在 `input-method-engine/lexicons/` 新建或修改 UTF-8 的 `.txt` 或 `.tsv`（兼容 UTF-8 BOM）。脚本会扫描子目录，`*.sample.tsv` 也会被读取。新增词表可按主题分文件，在文件开头用 `#` 注明来源；空行和注释不入库。

每行一个词。第一列是候选里要显示的文字；第二列可用 **一个 Tab** 分隔，填无声调的拼音，音节之间用空格。不支持第三列词频或权重。以下两行分别演示自动注音和手工注音：

```text
枪火摇
外星小绿猫	wai xing xiao lv mao
```

- 单列词由脚本尝试自动注音。多音词、人名、混有数字或字母的词，建议直接填写实际输入时使用的拼音。
- 同一个词若有多个要收录的读音，可以分行填写。目录内的显式读音优先于该词的自动注音，相同词和读音只保留一份。显式列的 `ü` 会转成 `v`。
- 查看[视频常用词](../input-method-engine/lexicons/video.txt)和 [B 站热梗样例](../input-method-engine/lexicons/bilibili-memes.sample.tsv)了解现有用法；[样例出处](../input-method-engine/README.md#维护领域词表)保留在输入引擎 README。

## 候选优先级

同一个拼音查询键下，[输入引擎](../input-method-engine/src/main/java/com/m0e_n00b/inputmethod/engine/WolvicInputEngine.kt)按输入场景合并候选：

| 输入场景 | 候选顺序（从前到后） |
| --- | --- |
| 搜索框 | 补充词库 → 基础词库 |
| 普通文本框 | 基础词库 → 补充词库 |

补充词库内部先按显示拼音排序，再按词条文本排序。单个词条不能设词频或权重，调整词表行顺序也不会改变候选排名。

优先级只决定同一个查询键内的顺序。候选栏会先列出按最长匹配拼出的组合结果，再按从长到短的拼音前缀列出候选，所以补充词不一定排在第一位。

## 生成与校验

从仓库根目录运行下面的 PowerShell 命令。先确保 `uv` 在 `PATH` 上；脚本声明了 Python 3.10+ 和 `pypinyin==0.55.0`，首次运行可能需要下载。生成器的三个位置参数依次是**源词表目录、输出 assets 目录、待审报告文件**。可单独运行，无需构建 APK：

```powershell
$out = 'input-method-engine/build/lexicon-preview'
uv run --no-project --script input-method-engine/tools/build_domain_dictionary.py `
    input-method-engine/lexicons "$out/assets" "$out/review.tsv"
if ($LASTEXITCODE -eq 0) {
    Get-Content -LiteralPath "$out/review.tsv" -Encoding utf8
}
```

[生成器](../input-method-engine/tools/build_domain_dictionary.py)会输出 `assets/ime/domain_pinyin.db` 和配套的 `assets/ime/domain_pinyin.sha256`。只有生成命令成功后才使用本次的产物，并检查 `review.tsv`：

- **只有表头**：没有待审词条。
- **有待审行**：这些读音本轮未入库。按「来源」列的文件和行号检查「原因」。读音不明确时确认读法并补第二列，再运行一次；超过 128 个拼音字符上限（不计空格）的条目，改收较短的有效词或移除。
- **命令报格式错**：按错误中的文件和行号检查 Tab 和拼音格式，例如把 `dan4 mu4` 改为 `dan mu`。格式错误会中止生成；不要使用上一次留下的产物。

## 打包与提交

Gradle 在各变体打包 assets 前自动生成词库。只想验证 Debug 变体的生成任务，可运行 `.\gradlew.bat :input-method-engine:generateDebugDomainDictionary`，待审报告位于 `input-method-engine/build/reports/domain-dictionary/debug/review.tsv`。需要新的 APK 时，按[开发指南](development.md#构建-debug-apk)重新构建；单独生成文件不会更新旧 APK。

核对报告，并运行生成器测试：

```powershell
uv run --no-project --with pypinyin==0.55.0 python -m unittest discover -s input-method-engine/tools
```

核对候选时，先在内置中文搜索框输入新词的完整拼音，参考[候选优先级](#候选优先级)。要移除词条，从源文件删掉后重新生成。提交词表源文件即可，不提交生成的数据库、哈希或待审报告。
