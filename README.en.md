# saka-code

[简体中文](README.md)

A terminal AI coding agent written in Java 21. Describe a task on the command line, and the agent reads and modifies files in the current directory, runs restricted build and test commands, and records the whole session as a replayable JSONL log.

Current version: v0.2 (P2: context injection and verification tools).

## Features

- Interactive terminal session (with history, Ctrl-C / Ctrl-D)
- OpenAI-compatible `/chat/completions` API, DeepSeek by default
- Tool-calling loop: `read_file`, `write_file`, `run_shell`, `run_test`, `grep`, `list_files`
- Project memory `AGENTS.md` auto-injected at startup (project root → current directory, appended per level)
- Task Spec `specs/current.md` auto-injected at startup; a warning is printed and logged when it is missing
- Test summary in the terminal: `› Test(mvn test -Dtest=HelloTest) → PASS (12.3s)`
- JSONL session logs, replayable offline with `--replay`

## Tools

| Tool | Description |
| --- | --- |
| `read_file(path, offset?, limit?)` | Read a text file with line numbers |
| `write_file(path, content)` | Write a file, creating parent directories |
| `run_shell(command)` | Whitelisted commands: `ls`, `cat`, `mvn compile`, `mvn test` |
| `run_test(test_class?)` | Run `mvn test`, optionally `-Dtest=<test_class>`; output truncated to 8000 characters |
| `grep(pattern, path?)` | Search file contents with a Java regex, returning `path:line:content` |
| `list_files(pattern)` | List files matching a glob pattern |

`grep` and `list_files` skip `.git`, `target`, `node_modules` and `.idea` by default.

## Context injection

At session startup the agent uses the git root (or the current directory when there is none) as the project root and loads:

- `AGENTS.md`: project root → current working directory, later levels appended rather than replacing earlier ones
- `specs/current.md`: the current task Spec

Both are injected as separate system messages, never mixed into user input. The terminal shows what was loaded; a missing Spec produces a `⚠` warning that is also written to the session log. See [AGENTS.md](AGENTS.md) and [specs/current.md](specs/current.md) in this repository for examples.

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
> Read specs/current.md and AGENTS.md, then run the relevant tests to verify the current implementation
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