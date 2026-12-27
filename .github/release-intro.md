### 功能

- 精确编辑：新增 `replace_text`（唯一匹配校验）与 `edit_multiple`（多处替换并返回每处状态）
- Diff 预览与审批：`write_file` / `replace_text` / `edit_multiple` 执行前展示统一 diff 并询问 `批准？(y/n)`；`n` 丢弃并记录拒绝日志；支持 `--auto-approve` 或 `~/.agent/config.json`
- Diff 落盘：完整 diff 保存到 `~/.agent/logs/{session}/diffs/`，终端只显示 `› Edit(文件) +N -M` 摘要
- 审查子 Agent：任务结束前自动对照 Spec 审查本轮 diff，越界时要求向用户报告
- 第一个 Skill：`skills/add-api/SKILL.md`，支持 `/add-api` 手动调用新增 API 接口流程
