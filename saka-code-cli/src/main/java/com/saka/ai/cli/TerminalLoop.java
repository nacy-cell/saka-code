package com.saka.ai.cli;

import com.saka.ai.agent.SkillRegistry;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

public final class TerminalLoop implements AutoCloseable {

    public static final String HISTORY_FILE_NAME = "history";
    private static final String PROMPT = "> ";

    private final LineReader reader;
    private final TerminalOutput output;
    private final PrintWriter out;
    private Supplier<String> promptSupplier = () -> PROMPT;
    private SkillRegistry skills;

    private TerminalLoop(LineReader reader, TerminalOutput output) {
        this.reader = reader;
        this.output = output;
        this.out = output.writer();
    }

    public static TerminalLoop open(Path historyFile) throws IOException {
        Path absoluteHistory = historyFile.toAbsolutePath().normalize();
        Path parent = absoluteHistory.getParent();
        if (parent != null)
            Files.createDirectories(parent);
        TerminalOutput output = TerminalOutput.open();
        LineReader reader = LineReaderBuilder.builder()
                .terminal(output.terminal())
                .appName("saka-code")
                .variable(LineReader.HISTORY_FILE, absoluteHistory.toString())
                .variable(LineReader.HISTORY_SIZE, 5000)
                .option(LineReader.Option.HISTORY_TIMESTAMPED, false)
                .build();
        return new TerminalLoop(reader, output);
    }

    public PrintWriter writer() {
        return out;
    }

    public void setPromptSupplier(Supplier<String> promptSupplier) {
        this.promptSupplier = Objects.requireNonNull(promptSupplier, "promptSupplier");
    }

    public void setSkillRegistry(SkillRegistry skills) {
        this.skills = skills;
    }

    public String readConfirmation() {
        try {
            return reader.readLine("");
        } catch (UserInterruptException | EndOfFileException e) {
            return null;
        }
    }

    public void run(Handler handler) {
        while (true) {
            String line;
            try {
                line = reader.readLine(promptSupplier.get());
            } catch (UserInterruptException e) {
                continue;
            } catch (EndOfFileException e) {
                break;
            }

            if (line == null)
                break;

            String input = line.trim();
            if (input.isEmpty())
                continue;
            if (isExitCommand(input))
                break;
            if ("/help".equals(input)) {
                printHelp();
                continue;
            }

            String agentInput = input;
            if (input.startsWith("/")) {
                Optional<String> expanded = skills == null
                        ? Optional.empty()
                        : skills.expandCommand(input);
                if (expanded.isEmpty()) {
                    out.println("未知命令: " + input + "。输入 /help 查看可用命令。");
                    out.flush();
                    continue;
                }
                agentInput = expanded.get();
            }

            try {
                handler.handle(agentInput);
            } catch (RuntimeException e) {
                out.println("✗ 内部错误: " + e.getMessage());
                out.flush();
            }
        }
        out.println();
        out.flush();
    }

    private static boolean isExitCommand(String input) {
        return "/exit".equals(input) || "/quit".equals(input);
    }

    private void printHelp() {
        out.println("命令：");
        out.println("  /help  显示帮助");
        out.println("  /exit  退出会话（Ctrl-D 相同）");
        if (skills != null) {
            for (String name : skills.names())
                out.println("  /" + name + "  按 skills/" + name + "/SKILL.md 执行 Skill");
        }
        out.println("阶段：初始 [规划] 仅可只读；输入“执行”进入 [执行]；测试通过后进入 [验证]");
        out.println("编辑：write_file / replace_text / edit_multiple 执行前展示 diff 并询问 批准？(y/n)；"
                + "完整 diff 保存到 ~/.agent/logs/<session>/diffs/");
        out.println("审查：任务结束前自动由审查子 Agent 对照 Spec 审查本轮 diff");
        out.flush();
    }

    @Override
    public void close() {
        output.close();
    }

    @FunctionalInterface
    public interface Handler {
        void handle(String input);
    }
}