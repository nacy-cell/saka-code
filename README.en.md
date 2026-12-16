# saka-code

[简体中文](README.md)

A terminal AI coding agent written in Java 21. Describe a task on the command line, and the agent reads and modifies files in the current directory, runs restricted build and test commands, and records the whole session as a replayable JSONL log.

## Features

- Interactive terminal session (with history, Ctrl-C / Ctrl-D)
- OpenAI-compatible `/chat/completions` API, DeepSeek by default
- Tool-calling loop: `read_file`, `write_file`, `run_shell`
- JSONL session logs, replayable offline with `--replay`

## Configuration

| Variable | Required | Default | Description |
| --- | --- | --- | --- |
| `SAKA_API_KEY` | Yes | — | API key for the model endpoint |
| `SAKA_BASE_URL` | No | `https://api.deepseek.com` | API base URL; `/chat/completions` is appended automatically (not duplicated if already present) |
| `SAKA_MODEL` | No | `deepseek-v4-flash` | Model name |
| `SAKA_TIMEOUT_SECONDS` | No | `180` | Timeout per model request, in seconds |

## Usage

Startup drops you into an interactive `>` prompt; just type your task:

```text
> Look at this project's structure, then add a unit test for ToolRegistry and run it
```

Built-in commands:

| Command | Description |
| --- | --- |
| `/help` | Show help |
| `/exit`, `/quit` | Exit the session (`Ctrl-D` does the same) |
| `Ctrl-C` | Discard the current input line without exiting |

Command-line arguments:

```bash
saka-code                        # start an interactive session
saka-code --replay <file.jsonl>  # replay a session log (same as -r)
saka-code --help                 # show help (same as -h)
```