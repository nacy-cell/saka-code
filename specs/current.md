# Spec: 精确编辑、Diff 审批与审查子 Agent

## 变更行为

新增 `replace_text` 与 `edit_multiple` 精确编辑工具；`write_file`、`replace_text`、`edit_multiple` 执行前生成统一 diff 并请求用户批准（`n` 丢弃并记录拒绝日志，非交互模式可通过 `--auto-approve` 或 `~/.agent/config.json` 的 `autoApprove` 跳过）；完整 diff 落盘到 `~/.agent/logs/{session}/diffs/`，终端只显示摘要行；任务结束前自动由独立审查子 Agent 对照 Spec 审查本轮 diff，不合规时向用户报告；新增 `skills/add-api/SKILL.md` 并支持 `/add-api` 手动调用。

## 接口契约

- `replace_text(path, old_text, new_text)`：`old_text` 必须唯一匹配，0 次或多次匹配返回错误并包含出现次数；成功后替换该处文本并保留文件其余内容
- `edit_multiple(edits)`：`edits` 为非空数组，每项 `{path, old_text, new_text}`，按顺序应用；返回每处状态（`applied` / `rejected` / `error`），`metadata.edits` 记录每处索引、路径与状态
- `write_file` / `replace_text` / `edit_multiple` 的 `metadata.changes` 记录每个改动文件的 `path`、`added`、`removed`、`status` 与 `diff_path`；用户拒绝时 `metadata.rejected=true`
- Diff 预览包含 `─── 待修改：{path} ───`、`+ N 行 / - M 行`、最多 40 行统一 diff（超出折叠）与 `批准？(y/n)`
- `SessionDiffStore`：将完整统一 diff 保存到 `~/.agent/logs/{session}/diffs/`，返回保存路径
- `DiffReviewer`：独立 system prompt，输入 Spec 全文 + diff 文件路径与内容，输出 `✓ 合规` 或 `✗ 越界：{文件}:{行号} — {原因}`（可多条）
- `SkillRegistry`：读取 `skills/<name>/SKILL.md`，支持 `/add-api [参数]` 展开为携带 Skill 全文的用户消息

## 数据变更

无

## 约束条件

- 只修改 `write_file` / `replace_text` / `edit_multiple` 的对外行为：新增 diff 审批与 diff 落盘；`read_file`、`run_shell`、`run_test`、`grep`、`list_files`、`report_spec_mismatch` 不变
- 用户拒绝的修改不得落盘；拒绝事件与审查结果以 `role=system` 记录到 JSONL 会话日志
- 审查子 Agent 不合规时 Agent 不得直接结束，必须向用户报告越界项
- `specs/current.md` 的修改保护覆盖全部编辑工具（`write_file`、`replace_text`、`edit_multiple`）；Reverse Sync 确认后须先单独更新 Spec
- 阶段权限仍由运行时强制执行：`PLANNING` 与 `VERIFYING` 不允许编辑工具
