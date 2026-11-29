# 贡献指南

## 开始改动前

1. 先[查找已有 Issue](https://github.com/Powdered-Delta/viriviri/issues)。如果已有讨论，在原 Issue 补充信息即可。
2. 没有对应记录时，优先[使用模板新建 Issue](https://github.com/Powdered-Delta/viriviri/issues/new/choose)，说明问题、影响和预期结果。新功能和较大的改动建议先在 Issue 里对齐范围；错字等小修可以直接提 PR。

## 提交 PR

- 每个 PR 聚焦一个问题。描述里写清改动原因、主要变化和验证结果；有未验证的情况也请注明。界面改动可附截图或录屏。
- 尽量在 PR 描述中关联 Issue。完整解决时写 `Closes #123`，PR 合并到默认分支后会关闭该 Issue。仅相关或只解决一部分时写 `相关 Issue：#123`，保留 Issue 供后续跟进。
- 提交前运行 `git diff --check`，并按改动范围完成[开发指南](docs/development.md#验证)中的检查。涉及头显表现时，注明是否做过实机验证。
