### 功能

- 新增验证工具：`run_test`（可传 `test_class` 单跑测试类，输出截断，无匹配测试判 FAIL）、`grep`、`list_files`
- 启动时自动注入项目记忆 `AGENTS.md`（项目根目录 → 当前目录逐层追加）与任务 Spec `specs/current.md`，终端提示加载结果与警告
- 终端测试结果摘要：`› Test(...) → PASS/FAIL (耗时)`
- 工具结果携带结构化 metadata；单轮工具调用上限提升至 30
