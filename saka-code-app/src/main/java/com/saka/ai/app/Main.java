package com.saka.ai.app;

import com.saka.ai.agent.*;
import com.saka.ai.cli.TerminalAgentListener;
import com.saka.ai.cli.TerminalLoop;
import com.saka.ai.cli.TerminalOutput;
import com.saka.ai.model.LlmConfig;
import com.saka.ai.model.OpenAiCompatibleClient;
import com.saka.ai.session.JsonlSessionLogger;
import com.saka.ai.session.SessionLogger;
import com.saka.ai.session.SessionReplayer;
import com.saka.ai.tools.*;
import com.saka.ai.types.Message;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class Main {

    private static final String AGENT_DIR = ".agent";

    public static void main(String[] args) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("参数错误: " + e.getMessage());
            printUsage();
            System.exit(2);
            return;
        }

        if (options.mode() == Mode.HELP) {
            printUsage();
            return;
        }
        if (options.mode() == Mode.REPLAY) {
            replay(options.replayFile());
            return;
        }
        runInteractive();
    }

    private static void runInteractive() {
        Path workingDirectory = Path.of("").toAbsolutePath().normalize();
        Path agentHome = Path.of(System.getProperty("user.home"), AGENT_DIR);

        LlmConfig config = LlmConfig.fromEnvironment();
        if (!config.hasApiKey()) {
            System.err.println("未找到 API Key，无法启动 Agent。");
            System.err.println("请设置环境变量 SAKA_API_KEY。");
            System.err.println("可选：SAKA_BASE_URL（默认 https://api.deepseek.com）");
            System.err.println("      SAKA_MODEL（默认 deepseek-v4-flash）");
            System.err.println("      SAKA_TIMEOUT_SECONDS（默认 180）");
            System.exit(1);
            return;
        }

        JsonlSessionLogger sessionLogger = null;
        TerminalLoop terminalLoop = null;
        try {
            sessionLogger = JsonlSessionLogger.open(agentHome.resolve("sessions"));
            terminalLoop = TerminalLoop.open(agentHome.resolve(TerminalLoop.HISTORY_FILE_NAME));
            PrintWriter terminalWriter = terminalLoop.writer();

            List<Tool> toolList = List.of(
                    new ReadFileTool(workingDirectory),
                    new WriteFileTool(workingDirectory),
                    new RunShellTool(workingDirectory),
                    new RunTestTool(workingDirectory),
                    new GrepTool(workingDirectory),
                    new ListFilesTool(workingDirectory),
                    new ReportSpecMismatchTool());
            ToolRegistry toolRegistry = new ToolRegistry(toolList);

            ProjectContext context = ProjectContextLoader.load(workingDirectory);
            Path specFile = context.specFile() != null
                    ? context.specFile()
                    : context.projectRoot().resolve(ProjectContextLoader.SPEC_FILE);
            PhaseStateMachine phases = new PhaseStateMachine();
            TerminalAgentListener listener = new TerminalAgentListener(terminalWriter);
            AgentLoop agent = new AgentLoop(
                    new OpenAiCompatibleClient(config),
                    toolRegistry,
                    sessionLogger,
                    listener,
                    context.systemPrompts(),
                    workingDirectory,
                    specFile,
                    phases);
            terminalLoop.setPromptSupplier(() -> phases.current().prefix() + " > ");


            printWelcome(terminalWriter, config, workingDirectory, sessionLogger.path());
            printContextStatus(terminalWriter, sessionLogger, context);

            terminalLoop.run(agent::runUserTurn);
        } catch (IOException e) {
            System.err.println("启动失败: " + e.getMessage());
            System.exit(1);
        } catch (RuntimeException e) {
            System.err.println("运行失败: " + e.getMessage());
            System.exit(1);
        } finally {
            if (terminalLoop != null)
                terminalLoop.close();
            if (sessionLogger != null) {
                try {
                    sessionLogger.close();
                } catch (RuntimeException e) {
                    System.err.println("关闭会话日志失败: " + e.getMessage());
                }
            }
        }
    }

    private static void replay(Path file) {
        if (!Files.isRegularFile(file)) {
            System.err.println("会话日志不存在: " + file);
            System.exit(1);
            return;
        }
        try (TerminalOutput output = TerminalOutput.open()) {
            SessionReplayer.replay(file, output.writer());
        } catch (IOException e) {
            System.err.println("回放失败: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void printWelcome(PrintWriter out, LlmConfig config,
                                     Path workingDirectory, Path sessionFile) {
        out.println("saka-code · P1");
        out.println("模型: " + config.model() + " · " + config.baseUrl());
        out.println("工作目录: " + workingDirectory);
        out.println("会话日志: " + sessionFile);
        out.println("输入 /help 查看命令，/exit 退出。");
        out.flush();
    }


    private static void printContextStatus(PrintWriter out, SessionLogger sessionLogger,
                                           ProjectContext context) {
        for (String notice : context.notices())
            out.println("✓ " + notice);
        for (String warning : context.warnings()) {
            out.println("⚠ " + warning);
            try {
                sessionLogger.logMessage(Message.system("[警告] " + warning));
            } catch (RuntimeException e) {
                out.println("⚠ 会话日志写入失败: " + e.getMessage());
            }
        }
        out.flush();
    }

    private static void printUsage() {
        System.out.println("""
                saka-code - Java CLI coding agent (P1)

                用法:
                  saka-code                 启动交互式会话
                  saka-code --replay <file> 回放一个 JSONL 会话日志
                  saka-code --help          显示帮助

                阶段:
                  启动默认 [规划]（仅只读工具），输入“执行”进入 [执行]；
                  run_test 通过后进入 [验证]（仅 run_test 与只读工具），失败回到 [执行]。

                启动时自动加载:
                  AGENTS.md         项目记忆（项目根目录 → 当前目录，逐层追加）
                  specs/current.md  当前任务 Spec（项目根目录）

                环境变量:
                  SAKA_API_KEY          API Key（必需）
                  SAKA_BASE_URL         接口地址（默认 https://api.deepseek.com）
                  SAKA_MODEL            模型名（默认 deepseek-v4-flash）
                  SAKA_TIMEOUT_SECONDS  请求超时秒数（默认 180）
                """);
    }

    private enum Mode {
        INTERACTIVE,
        REPLAY,
        HELP
    }

    private record Options(Mode mode, Path replayFile) {

        static Options parse(String[] args) {
            if (args == null || args.length == 0)
                return new Options(Mode.INTERACTIVE, null);
            if (args.length == 1 && ("--help".equals(args[0]) || "-h".equals(args[0])))
                return new Options(Mode.HELP, null);

            if (args.length == 2 && ("--replay".equals(args[0]) || "-r".equals(args[0])))
                return new Options(Mode.REPLAY, Path.of(args[1]));
            throw new IllegalArgumentException("未知参数: " + String.join(" ", args));
        }
    }
}