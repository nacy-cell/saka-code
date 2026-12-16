### 功能

- 交互式终端会话（支持历史记录、Ctrl-C / Ctrl-D）
- OpenAI 兼容的 `/chat/completions` 接口，默认接入 DeepSeek
- 工具调用循环：`read_file`、`write_file`、`run_shell`
- JSONL 会话日志，可用 `--replay` 离线回放