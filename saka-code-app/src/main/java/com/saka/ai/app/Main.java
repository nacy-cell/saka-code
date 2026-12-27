package com.saka.ai.app;

import com.saka.ai.agent.*;
import com.saka.ai.cli.TerminalAgentListener;
import com.saka.ai.cli.TerminalLoop;
import com.saka.ai.cli.TerminalOutput;
import com.saka.ai.model.LlmConfig;
import com.saka.ai.model.OpenAiCompatibleClient;
import com.saka.ai.session.JsonlSessionLogger;
import com.saka.ai.session.SessionDiffStore;
import com.saka.ai.session.SessionLogger;
import com.saka.ai.session.SessionReplayer;
import com.saka.ai.tools.*;
import com.saka.ai.types.ChangeApprover;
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
        runInteractive(options);
    }

    private static void runInteractive(Options options) {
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

        AutoApproveConfig.Result approvalConfig = AutoApproveConfig.load(
                agentHome.resolve(AutoApproveConfig.FILE_NAME), options.autoApprove());

        JsonlSessionLogger sessionLogger = null;
        TerminalLoop terminalLoop = null;
        try {
            sessionLogger = JsonlSessionLogger.open(agentHome.resolve("sessions"));
            terminalLoop = TerminalLoop.open(agentHome.resolve(TerminalLoop.HISTORY_FILE_NAME));
            PrintWriter terminalWriter = terminalLoop.writer();

            ProjectContext context = ProjectContextLoader.load(workingDirectory);
            Path specFile = context.specFile() != null
                    ? context.specFile()
                    : context.projectRoot().resolve(ProjectContextLoader.SPEC_FILE);
            PhaseStateMachine phases = new PhaseStateMachine();
            TerminalAgentListener listener = new TerminalAgentListener(
                    terminalWriter, phases::current, terminalLoop::readConfirmation);

            boolean autoApprove = approvalConfig.autoApprove();
            ChangeApprover approver = autoApprove ? ChangeApprover.AUTO : listener;
            SessionDiffStore diffStore = SessionDiffStore.forSession(sessionLogger.path());

            List<Tool> toolList = List.of(
                    new ReadFileTool(workingDirectory),
                    new WriteFileTool(workingDirectory, approver, diffStore),
                    new ReplaceTextTool(workingDirectory, approver, diffStore),
                    new EditMultipleTool(workingDirectory, approver, diffStore),
                    new RunShellTool(workingDirectory),
                    new RunTestTool(workingDirectory),
                    new GrepTool(workingDirectory),
                    new ListFilesTool(workingDirectory),
                    new ReportSpecMismatchTool());
            ToolRegistry toolRegistry = new ToolRegistry(toolList);

            AgentLoop agent = new AgentLoop(
                    new OpenAiCompatibleClient(config),
                    toolRegistry,
                    sessionLogger,
                    listener,
                    context.systemPrompts(),
                    workingDirectory,
                    specFile,
                    phases);
            SkillRegistry skills = new SkillRegistry(context.projectRoot().resolve("skills"));
            terminalLoop.setSkillRegistry(skills);
            terminalLoop.setPromptSupplier(() -> phases.current().prefix() + " > ");

            printWelcome(terminalWriter, config, workingDirectory, sessionLogger.path(),
                    autoApprove, diffStore.directory(), skills);
            printContextStatus(terminalWriter, sessionLogger, context);
            if (approvalConfig.warning() != null) {
                terminalWriter.println("⚠ " + approvalConfig.warning());
                terminalWriter.flush();
                try {
                    sessionLogger.logMessage(Message.system("[警告] " + approvalConfig.warning()));
                } catch (RuntimeException e) {
                    terminalWriter.println("⚠ 会话日志写入失败: " + e.getMessage());
                    terminalWriter.flush();
                }
            }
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
                                     Path workingDirectory, Path sessionFile,
                                     boolean autoApprove, Path diffDirectory,
                                     SkillRegistry skills) {
        out.println("saka-code · P4");
        out.println("模型: " + config.model() + " · " + config.baseUrl());
        out.println("工作目录: " + workingDirectory);
        out.println("会话日志: " + sessionFile);
        out.println("Diff 审批: " + (autoApprove ? "自动批准（--auto-approve 或配置文件）" : "交互确认 (y/n)"));
        out.println("Diff 目录: " + diffDirectory);
        if (!skills.names().isEmpty())
            out.println("Skills: " + skills.names().stream().map(name -> "/" + name).toList());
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
                saka-code - Java CLI coding agent (P4)

                用法:
                  saka-code                  启动交互式会话
                  saka-code --auto-approve   跳过 diff 审批，自动应用修改
                  saka-code --replay <file>  回放一个 JSONL 会话日志
                  saka-code --help           显示帮助

                阶段:
                  启动默认 [规划]（仅只读工具），输入“执行”进入 [执行]；
                  run_test 通过后进入 [验证]（仅 run_test 与只读工具），失败回到 [执行]。

                编辑与审查:
                  write_file / replace_text / edit_multiple 执行前展示统一 diff 并询问 批准？(y/n)；
                  完整 diff 保存到 ~/.agent/logs/<session>/diffs/；
                  任务结束前自动由审查子 Agent 对照 Spec 审查本轮 diff。

                启动时自动加载:
                  AGENTS.md         项目记忆（项目根目录 → 当前目录，逐层追加）
                  specs/current.md  当前任务 Spec（项目根目录）
                  skills/<name>/SKILL.md  手动 Skill，通过 /<name> 调用

                配置文件 (~/.agent/config.json):
                  {"autoApprove": true}  跳过 diff 审批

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

    private record Options(Mode mode, Path replayFile, boolean autoApprove) {
        static Options parse(String[] args) {
            boolean help = false;
            boolean autoApprove = false;
            Path replay = null;
            if (args != null) {
                for (int i = 0; i < args.length; i++) {
                    switch (args[i]) {
                        case "--help", "-h" -> help = true;
                        case "--auto-approve" -> autoApprove = true;
                        case "--replay", "-r" -> {
                            if (i + 1 >= args.length)
                                throw new IllegalArgumentException("--replay 需要指定会话日志文件");
                            replay = Path.of(args[++i]);
                        }
                        default -> throw new IllegalArgumentException("未知参数: " + args[i]);
                    }
                }
            }
            if (help)
                return new Options(Mode.HELP, null, autoApprove);
            if (replay != null)
                return new Options(Mode.REPLAY, replay, autoApprove);
            return new Options(Mode.INTERACTIVE, null, autoApprove);
        }
    }
}