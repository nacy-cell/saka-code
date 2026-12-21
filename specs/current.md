# Spec: 上下文注入与验证工具

## 变更行为

启动会话时自动加载项目根目录的 `specs/current.md` 与 `AGENTS.md`（根目录 → 当前目录逐层追加），作为 system 消息注入；新增 `run_test`、`grep`、`list_files` 三个验证工具，并让终端显示测试 PASS/FAIL 摘要。

## 接口契约

- `run_test(test_class?)`：执行 `mvn test`，可选 `-Dtest=<test_class>` 并附加 `-Dsurefire.failIfNoSpecifiedTests=false`（多模块下行不因其他模块无匹配测试而失败）；若指定了 `test_class` 但实际没有任何测试执行，返回 FAIL；返回 PASS/FAIL、耗时、退出码与截断至 8000 字符的输出
- `grep(pattern, path?)`：Java 正则搜索文件内容，返回 `path:line:content`
- `list_files(pattern)`：glob 列出文件，返回相对路径
- `ProjectContextLoader.load(workingDirectory)`：返回 system prompts、加载成功提示与警告

## 数据变更

无

## 约束条件

- Spec 与项目记忆只作为 system 消息注入，不混入用户输入
- 未找到 `specs/current.md` 时向终端输出警告，并记录到会话日志
- `run_test` 只允许 `mvn test`；`test_class` 必须是合法 Java 类名
- `grep` 与 `list_files` 跳过 `.git`、`target`、`node_modules`、`.idea`
- 不修改现有工具 `read_file`、`write_file`、`run_shell` 的对外行为