# saka-code

[English](README.en.md)

用 Java 21 编写的终端 AI 编码 Agent。在命令行描述任务，Agent 会读写当前目录的文件、运行受限的构建与测试命令，并把整个会话记录为可回放的 JSONL 日志。

## 特性

- 交互式终端：历史记录、Ctrl-C / Ctrl-D、`/help`、`/exit`
- 兼容 OpenAI `/chat/completions`，默认接入 DeepSeek
- 阶段门禁：`[规划]` 仅允许只读工具，输入“执行”进入 `[执行]`，`run_test` 通过后进入 `[验证]`；提示符与输出均带阶段前缀
- 失败保护：`run_test` 连续失败 3 次自动暂停，汇总失败任务、最后 30 行输出与已尝试修复
- Reverse Sync：代码与 Spec 不一致时通过 `report_spec_mismatch` 上报并等待确认；回复 `y`/`是` 后须先更新 Spec 才能继续，`n`/`否` 保持 Spec 不变，确认前禁止修改 Spec
- 启动时自动加载 `AGENTS.md` 与 `specs/current.md`
- JSONL 会话日志，支持 `--replay` 离线回放

## 快速开始

需要 Java 21 和 Maven。Windows 上 `run_shell` 依赖 Git for Windows。

```bash
mvn -DskipTests package
export SAKA_API_KEY=你的APIKey
java -jar saka-code-app/target/saka-code-app-*-all.jar
```

启动后进入 `[规划] >` 提示符，直接输入任务：

```text
[规划] > 阅读 specs/current.md 与 AGENTS.md，然后运行相关测试确认当前实现
```

规划完成后输入“执行”进入 `[执行]` 阶段。

## 配置

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SAKA_API_KEY` | — | API Key（必需） |
| `SAKA_BASE_URL` | `https://api.deepseek.com` | 接口地址，自动补 `/chat/completions` |
| `SAKA_MODEL` | `deepseek-v4-flash` | 模型名称 |
| `SAKA_TIMEOUT_SECONDS` | `180` | 单次模型请求超时（秒） |

## 命令

```bash
saka-code                        # 启动交互式会话
saka-code --replay <file.jsonl>  # 回放会话日志（-r）
saka-code --help                 # 显示帮助（-h）
```

终端内置命令：`/help`、`/exit`、`/quit`；`Ctrl-C` 放弃当前输入，`Ctrl-D` 退出。

## 工具

| 工具 | 说明 |
| --- | --- |
| `read_file(path, offset?, limit?)` | 带行号读取文本文件 |
| `write_file(path, content)` | 写入文件，自动创建父目录 |
| `run_shell(command)` | 白名单：`ls`、`cat`、`mvn compile`、`mvn test` |
| `run_test(test_class?)` | 执行 `mvn test`，可选 `-Dtest=<test_class>` |
| `grep(pattern, path?)` | 正则搜索内容，返回 `path:line:content` |
| `list_files(pattern)` | 按 glob 列出文件 |
| `report_spec_mismatch(spec, actual, location)` | 报告代码与 Spec 不一致（`file:line`），触发 Reverse Sync |

## 开发

```bash
mvn compile  # 编译
mvn test     # 运行测试
```

项目约定与模块结构见 [AGENTS.md](AGENTS.md)。