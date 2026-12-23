# Spec: 阶段门禁与迭代约束

## 变更行为

运行时维护阶段状态机（PLANNING / EXECUTING / VERIFYING）并按阶段强制限制工具权限；`run_test` 连续失败 3 次时暂停并报告失败任务、最后 30 行输出与已尝试修复列表；发现代码与 Spec 不一致时通过 Reverse Sync 向用户报告 Spec 描述与实际发现（含文件:行号），等待用户确认是否更新 Spec，未确认前不得修改 Spec。

## 接口契约

- `PhaseStateMachine`：初始 `PLANNING`；用户输入“执行”或确认计划后切换到 `EXECUTING`；`run_test` 通过从 `EXECUTING` 切换到 `VERIFYING`，失败从 `VERIFYING` 切回 `EXECUTING`；`PLANNING` 仅允许 `read_file`、`grep`、`list_files`，`EXECUTING` 允许全部工具，`VERIFYING` 仅允许 `run_test` 与只读工具；`report_spec_mismatch` 在各阶段均可用
- `AgentPhase`：终端前缀 `[规划]` / `[执行]` / `[验证]`，用于提示符与每行 Agent / 工具输出
- 被阶段拒绝的工具调用返回错误 `ToolResult`，提示当前阶段与切换方式
- 重试上限：`run_test` 连续失败 3 次时触发 `AgentListener.onRetryLimitReached(RetryLimitReport)`，输出失败任务、最后一次测试、已尝试修复列表与最后 30 行输出，并暂停当前轮次等待用户指令；测试通过或暂停后计数清零
- `report_spec_mismatch(spec, actual, location)`：`location` 必须是 `file:line`（可带行范围）；`metadata` 含 `spec_mismatch=true`、`spec`、`actual`、`location`；运行时暂停并输出 Spec 描述 vs 实际发现（文件:行号），等待用户确认是否更新 Spec
- 用户确认更新 Spec 后，必须先以 `write_file` 更新 `specs/current.md`，完成前阻止其他修改；用户拒绝时保持 Spec 不变；未经 Reverse Sync 确认直接写 `specs/current.md` 返回错误
- `run_test` 工具 `metadata` 新增 `tail_30`（最后 30 行输出）

## 数据变更

无

## 约束条件

- 阶段权限与 Spec 修改门禁由运行时强制执行，不依赖模型遵守 prompt
- 阶段切换、重试暂停、Reverse Sync 报告与用户决定均以 `role=system` 记录到 JSONL 会话日志
- Agent 不得自行决定以代码还是 Spec 为准，也不得未经用户确认修改 `specs/current.md`
- 不修改现有工具 `read_file`、`write_file`、`run_shell`、`run_test`、`grep`、`list_files` 的对外行为（`run_test` 仅新增 `metadata` 字段）