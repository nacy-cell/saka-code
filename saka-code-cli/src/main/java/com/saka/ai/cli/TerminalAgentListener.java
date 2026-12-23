package com.saka.ai.cli;

import com.saka.ai.agent.AgentListener;
import com.saka.ai.agent.AgentPhase;
import com.saka.ai.agent.RetryLimitReport;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolCallText;
import com.saka.ai.types.ToolResult;

import java.io.PrintWriter;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

public final class TerminalAgentListener implements AgentListener {

    private static final int MAX_ERROR_LINES = 4;

    private final PrintWriter out;
    private final Supplier<AgentPhase> phaseSupplier;
    private AgentPhase fallbackPhase = AgentPhase.PLANNING;

    private static final String TEST_TOOL = "run_test";

    public TerminalAgentListener(PrintWriter out) {
        this(out, null);
    }

    public TerminalAgentListener(PrintWriter out, Supplier<AgentPhase> phaseSupplier) {
        this.out = Objects.requireNonNull(out, "out");
        this.phaseSupplier = phaseSupplier;
    }

    private AgentPhase phase() {
        return phaseSupplier == null ? fallbackPhase : phaseSupplier.get();
    }

    private String prefix() {
        return phase().prefix();
    }

    @Override
    public void onAssistantText(String text) {
        if (text == null || text.isBlank())
            return;
        String[] lines = text.strip().split("\\R", -1);
        out.println(prefix() + " ⏺ " + lines[0]);
        for (int i = 1; i < lines.length; i++)
            out.println("  " + lines[i]);
        out.flush();
    }

    public void onToolCall(ToolCall call) {
        if (TEST_TOOL.equals(call.name()))
            return; // rendered with the result so PASS/FAIL and duration stay on one line
        out.println(prefix() + " › " + ToolCallText.summary(call));
        out.flush();
    }

    @Override
    public void onToolResult(ToolCall call, ToolResult result) {
        if (TEST_TOOL.equals(call.name())) {
            renderTestResult(call, result);
            return;
        }
        if (!result.error())
            return;
        renderToolFailure(call, result);
    }

    @Override
    public void onWarning(String message) {
        out.println(prefix() + " ⚠ " + message);
        out.flush();
    }

    @Override
    public void onError(String message) {
        out.println(prefix() + " ✗ " + message);
        out.flush();
    }

    @Override
    public void onToolLimitReached(int limit) {
        out.println(prefix() + " ⚠ 已达到单轮工具调用上限 (" + limit + ")，已暂停。输入“继续”可再次推进。");
        out.flush();
    }

    @Override
    public void onPhaseChanged(AgentPhase from, AgentPhase to) {
        fallbackPhase = to;
        out.println("── 阶段切换: " + from.prefix() + " → " + to.prefix() + " ──");
        out.flush();
    }

    private void renderTestResult(ToolCall call, ToolResult result) {
        Map<String, Object> metadata = result.metadata();
        if (!(metadata.get("passed") instanceof Boolean passed)) {
            if (result.error())
                renderToolFailure(call, result);
            return;
        }

        String command = metadata.get("command") instanceof String text
                ? text
                : ToolCallText.summary(call);
        String duration = metadata.get("duration_text") instanceof String text ? text : "";
        boolean timedOut = Boolean.TRUE.equals(metadata.get("timed_out"));
        String status = passed ? "PASS" : timedOut ? "TIMEOUT" : "FAIL";

        out.println(prefix() + " › Test(" + command + ") → " + status
                + (duration.isEmpty() ? "" : " (" + duration + ")"));
        if (!passed) {
            String tail = metadata.get("tail") instanceof String text ? text.strip() : "";
            if (!tail.isEmpty()) {
                for (String line : tail.split("\\R"))
                    out.println("    " + line);
            }
        }
        out.flush();
    }

    private void renderToolFailure(ToolCall call, ToolResult result) {
        out.println("  ✗ " + call.name() + " 执行失败:");
        String[] lines = result.content().strip().split("\\R");
        int printed = 0;
        for (String line : lines) {
            if (line.isBlank())
                continue;
            out.println(prefix() + "    " + line);
            if (++printed >= MAX_ERROR_LINES) {
                if (lines.length > printed)
                    out.println("    ...");
                break;
            }
        }
        out.flush();
    }

    @Override
    public void onRetryLimitReached(RetryLimitReport report) {
        out.println(prefix() + " ⚠ run_test 连续失败 " + report.failures()
                + " 次，已暂停并等待用户指令。");
        out.println("失败任务: " + report.task());
        out.println("最后一次测试: " + report.testCommand());
        out.println("已尝试修复:");
        if (report.attemptedFixes().isEmpty()) {
            out.println("  （无）");
        } else {
            int index = 1;
            for (String fix : report.attemptedFixes())
                out.println("  " + index++ + ". " + fix);
        }
        out.println("最后 30 行输出:");
        String tail = report.tailOutput().strip();
        if (tail.isEmpty()) {
            out.println("  （无输出）");
        } else {
            for (String line : tail.split("\\R"))
                out.println("    " + line);
        }
        out.flush();
    }
}