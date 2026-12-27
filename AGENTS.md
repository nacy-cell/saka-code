# saka-code 项目约定

## 构建

- 编译：`mvn compile`
- 测试：`mvn test`
- 单测：`mvn test -Dtest=XxxTest -Dsurefire.failIfNoSpecifiedTests=false`（Agent 内优先用 `run_test(test_class=XxxTest)`）
- 打包：`mvn -DskipTests package`，产物为 `saka-code-app/target/saka-code-app-*-all.jar`

## 模块结构

- `saka-code-types`：消息、工具调用/结果、异常等共享类型，不依赖其他模块
- `saka-code-model`：LLM 客户端与响应解析
- `saka-code-tools`：工具实现与注册（`Tool`、`ToolRegistry`）
- `saka-code-session`：JSONL 会话日志、diff 落盘（`SessionDiffStore`）与回放
- `saka-code-agent`：Agent 主循环、system prompt、启动上下文加载、阶段状态机与 Reverse Sync 门禁、审查子 Agent（`DiffReviewer`）与 Skill 加载（`SkillRegistry`）
- `saka-code-cli`：JLine 终端交互与输出渲染（含 diff 审批预览）
- `saka-code-app`：启动装配入口

依赖方向：`app → cli → agent → model / tools / session → types`；`jline` 仅由 `cli` 引入。

## 约定

- Java 21，Maven 多模块；保持依赖方向，不新增反向依赖。
- 工具名使用 snake_case；新工具需在 `Main` 注册并补单元测试。
- 给模型的工具输出放在 `ToolResult.content()`；只给终端/审计用的结构化信息放在 `metadata()`。
- 测试使用 JUnit 5，不依赖网络与外部服务。
- 会话日志是审计材料，保持 JSONL 每行一条记录的格式。
- 启动上下文约定：项目根目录 `AGENTS.md`（根目录 → 当前目录逐层追加）与 `specs/current.md`。
- 阶段权限由 `PhaseStateMachine` 强制执行（`PLANNING` 只读、`EXECUTING` 全部、`VERIFYING` 仅 `run_test` 与只读；`report_spec_mismatch` 各阶段可用）。
- 修改 `specs/current.md` 必须先经 `report_spec_mismatch` 与用户确认；确认后需先更新 Spec 再执行其他修改；保护覆盖 `write_file`、`replace_text`、`edit_multiple`。
- `write_file`、`replace_text`、`edit_multiple` 执行前经 `ChangeApprover` 审批并生成统一 diff；完整 diff 由 `DiffSink` 落盘到 `~/.agent/logs/{session}/diffs/`，终端只显示摘要；用户拒绝的修改不得写入。
- 任务结束前 `DiffReviewer` 自动对照 Spec 审查本轮 diff；不合规时 Agent 不得直接结束，必须向用户报告。
- 手动 Skill 位于 `skills/<name>/SKILL.md`，通过 `/<name>` 调用（如 `/add-api`）。
- `run_test` 连续失败 3 次会暂停当前轮次并等待用户指令；阶段切换、重试暂停、Reverse Sync、diff 拒绝与审查结果以 `role=system` 写入会话日志。