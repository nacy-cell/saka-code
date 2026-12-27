# Skill: add-api

## 触发

手动命令 `/add-api [接口描述]`（`skills/add-api/SKILL.md`）。

## 步骤

1. 读取现有 Controller 模式：使用 `list_files` 定位现有 Controller，并用 `read_file` / `grep` 了解路由、响应格式、异常处理与依赖注入约定；同时阅读 `AGENTS.md` 与 `specs/current.md`。
2. 生成新 Controller：遵循现有 Controller 的包结构、命名、注解与返回格式新增接口；只实现请求中描述的接口，不改变既有接口行为，不修改无关文件。
3. 生成测试：在对应的测试目录新增或扩展测试类，覆盖新增接口的正常路径与至少一个边界或异常路径，测试命名与断言风格与现有测试一致。
4. 运行测试：调用 `run_test(test_class=<新测试类>)` 验证新增接口；失败时根据失败输出修复后重试，通过后再运行相关回归测试。

## 约束

- 严格遵循 `specs/current.md` 与 `AGENTS.md`，不做 Spec 之外的修改。
- `write_file`、`replace_text`、`edit_multiple` 执行前会展示 diff 并请求用户批准，被拒绝时先与用户确认。
- 不得自行修改 `specs/current.md`；发现不一致时调用 `report_spec_mismatch` 等待用户确认。
- 任务结束前审查子 Agent 会对照 Spec 审查 diff；若报告越界，必须如实向用户报告。
