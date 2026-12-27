# saka-code

[简体中文](README.md)

A terminal AI coding agent written in Java 21. Describe a task on the command line; the agent reads and modifies files in the current directory, runs restricted build and test commands, and records the whole session as a replayable JSONL log.

## Features

- Interactive terminal with history, Ctrl-C / Ctrl-D, `/help`, `/exit`, and `/add-api`
- OpenAI-compatible `/chat/completions` API, DeepSeek by default
- Phase gates: `[规划]` allows read-only tools only, “执行” moves to `[执行]`, and a passing `run_test` moves to `[验证]`; prompts and output carry the phase prefix
- Precise editing: `replace_text` requires a unique `old_text` match; `edit_multiple` applies several replacements in one call and returns the status of each edit
- Diff preview and approval: before `write_file` / `replace_text` / `edit_multiple`, the runtime shows a unified diff (up to 40 lines, folded beyond) and asks `批准？(y/n)`; `n` discards the change and logs the rejection; `--auto-approve` or a config file skips approval
- Diff persistence: full diffs are saved under `~/.agent/logs/{session}/diffs/`, while the terminal only shows a summary such as `› Edit(Service.java) +12 -3`
- Review sub-agent: before a task ends, an independent reviewer checks the turn's diffs against the Spec and outputs `✓ 合规` or `✗ 越界：{file}:{line} — {reason}`; violations must be reported to the user
- First skill: `skills/add-api/SKILL.md`, invoked manually with `/add-api`
- Failure guard: after 3 consecutive `run_test` failures the agent pauses and summarizes the failed task, the last 30 output lines, and attempted fixes
- Reverse Sync: when code disagrees with the Spec, `report_spec_mismatch` reports it and waits for confirmation; replying `y`/`是` requires updating the Spec before continuing, `n`/`否` keeps it unchanged, and unconfirmed Spec edits are rejected
- Auto-loads `AGENTS.md` and `specs/current.md` at startup
- JSONL session logs, replayable offline with `--replay`

## Quick start

Requires Java 21 and Maven. On Windows, `run_shell` depends on Git for Windows.

```bash
mvn -DskipTests package
export SAKA_API_KEY=your-api-key
java -jar saka-code-app/target/saka-code-app-*-all.jar
```

Startup drops you into a `[规划] >` prompt; just type your task:

```text
[规划] > Read specs/current.md and AGENTS.md, then run the relevant tests to verify the current implementation
```

Type “执行” after planning to enter the `[执行]` phase.

## Configuration

| Variable | Default | Description |
| --- | --- | --- |
| `SAKA_API_KEY` | — | API key (required) |
| `SAKA_BASE_URL` | `https://api.deepseek.com` | API base URL; `/chat/completions` is appended automatically |
| `SAKA_MODEL` | `deepseek-v4-flash` | Model name |
| `SAKA_TIMEOUT_SECONDS` | `180` | Timeout per model request, in seconds |

Config file `~/.agent/config.json`:

```json
{"autoApprove": true}
```

When `autoApprove` is `true`, diff approval is skipped, same as `--auto-approve`.

## Commands

```bash
saka-code                        # start an interactive session
saka-code --auto-approve         # skip diff approval and apply edits automatically
saka-code --replay <file.jsonl>  # replay a session log (-r)
saka-code --help                 # show help (-h)
```

In-session commands: `/help`, `/exit`, `/quit`; skill commands `/<name>` (such as `/add-api [endpoint description]`) load `skills/<name>/SKILL.md` and send it to the agent as the user message. `Ctrl-C` discards the current input, `Ctrl-D` exits.

## Tools

| Tool | Description |
| --- | --- |
| `read_file(path, offset?, limit?)` | Read a text file with line numbers |
| `write_file(path, content)` | Write a file, creating parent directories; shows a diff and asks for approval |
| `replace_text(path, old_text, new_text)` | Replace a unique `old_text` match; fails with the occurrence count when not unique; shows a diff and asks for approval |
| `edit_multiple(edits)` | Apply several `{path, old_text, new_text}` replacements in order and return each edit's status; shows a diff per file and asks for approval |
| `run_shell(command)` | Whitelist: `ls`, `cat`, `mvn compile`, `mvn test` |
| `run_test(test_class?)` | Run `mvn test`, optionally `-Dtest=<test_class>` |
| `grep(pattern, path?)` | Regex search returning `path:line:content` |
| `list_files(pattern)` | List files matching a glob |
| `report_spec_mismatch(spec, actual, location)` | Report a code/Spec mismatch (`file:line`) and trigger Reverse Sync |

## Development

```bash
mvn compile  # compile
mvn test     # run tests
```

See [AGENTS.md](AGENTS.md) for project conventions and module layout.
