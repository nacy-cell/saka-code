### 功能

- 阶段状态机：初始 `[规划]` 仅只读工具，用户输入“执行”进入 `[执行]`，`run_test` 通过后进入 `[验证]`；终端提示符与输出带阶段前缀
- 重试上限：`run_test` 连续失败 3 次自动暂停，输出失败任务、最后 30 行输出与已尝试修复列表
- Reverse Sync：新增 `report_spec_mismatch` 工具；代码与 Spec 不一致时等待用户确认是否更新 Spec，未确认前禁止修改 `specs/current.md`
- 阶段切换、重试暂停与 Reverse Sync 事件记录到 JSONL 会话日志