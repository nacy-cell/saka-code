# saka-code

[English](README.en.md)

用 Java 21 编写的终端 AI 编码 Agent。在命令行里向模型描述任务，Agent 会读取和修改当前目录下的文件、运行受限的构建与测试命令，并把整个过程记录成可回放的 JSONL 会话日志。

当前版本：v0.2（P2：上下文注入与验证工具）。

## 功能

- 交互式终端会话（支持历史记录、Ctrl-C / Ctrl-D）
- OpenAI 兼容的 `/chat/completions` 接口，默认接入 DeepSeek
- 工具调用循环：`read_file`、`write_file`、`run_shell`、`run_test`、`grep`、`list_files`
- 启动时自动注入项目记忆 `AGENTS.md`（项目根目录 → 当前目录，逐层追加）
- 启动时自动注入任务 Spec `specs/current.md`，缺失时输出警告并写入会话日志
- 测试结果终端摘要：`› Test(mvn test -Dtest=HelloTest) → PASS (12.3s)`
- JSONL 会话日志，可用 `--replay` 离线回放

## 工具

| 工具 | 说明 |
| --- | --- |
| `read_file(path, offset?, limit?)` | 带行号读取文本文件 |
| `write_file(path, content)` | 写入文件，自动创建父目录 |
| `run_shell(command)` | 白名单命令：`ls`、`cat`、`mvn compile`、`mvn test` |
| `run_test(test_class?)` | 执行 `mvn test`，可选 `-Dtest=<test_class>`；输出截断至 8000 字符 |
| `grep(pattern, path?)` | Java 正则搜索文件内容，返回 `path:line:content` |
| `list_files(pattern)` | glob 列出文件，返回相对路径 |

`grep` 与 `list_files` 默认跳过 `.git`、`target`、`node_modules`、`.idea`。

## 上下文注入

启动会话时，Agent 以 git 根目录（找不到时用当前目录）为项目根，加载：

- `AGENTS.md`：项目根目录 → 当前工作目录，后加载内容追加而非覆盖
- `specs/current.md`：当前任务 Spec

两者作为独立的 system 消息注入，不混入用户输入。终端显示加载结果；未找到 Spec 时输出 `⚠` 警告，并记录到会话日志。仓库内的 [AGENTS.md](AGENTS.md) 与 [specs/current.md](specs/current.md) 可直接参考。

## 配置

| 环境变量 | 必需 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `SAKA_API_KEY` | 是 | — | 模型接口的 API Key |
| `SAKA_BASE_URL` | 否 | `https://api.deepseek.com` | 接口地址；自动追加 `/chat/completions`（已以它结尾时不重复追加） |
| `SAKA_MODEL` | 否 | `deepseek-v4-flash` | 模型名称 |
| `SAKA_TIMEOUT_SECONDS` | 否 | `180` | 单次模型请求超时（秒） |

## 使用

启动后进入交互提示符 `>`，直接输入任务即可，例如：

```text
> 阅读 specs/current.md 与 AGENTS.md，然后运行相关测试确认当前实现
```

内置命令：

| 命令 | 说明 |
| --- | --- |
| `/help` | 显示帮助 |
| `/exit`、`/quit` | 退出会话（`Ctrl-D` 相同） |
| `Ctrl-C` | 放弃当前输入行，不退出 |

命令行参数：

```bash
saka-code                        # 启动交互式会话
saka-code --replay <file.jsonl>  # 回放会话日志（-r 同义）
saka-code --help                 # 显示帮助（-h 同义）
```