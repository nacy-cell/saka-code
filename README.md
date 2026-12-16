# saka-code

[English](README.en.md)

用 Java 21 编写的终端 AI 编码 Agent 。在命令行里向模型描述任务，Agent 会读取和修改当前目录下的文件、运行受限的构建与测试命令，并把整个过程记录成可回放的 JSONL 会话日志。

## 功能

- 交互式终端会话（支持历史记录、Ctrl-C / Ctrl-D）
- OpenAI 兼容的 `/chat/completions` 接口，默认接入 DeepSeek
- 工具调用循环：`read_file`、`write_file`、`run_shell`
- JSONL 会话日志，可用 `--replay` 离线回放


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
> 看一下这个项目的结构，然后给 ToolRegistry 补一个单元测试并运行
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
