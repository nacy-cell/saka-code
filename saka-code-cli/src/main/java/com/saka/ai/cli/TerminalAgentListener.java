package com.saka.ai.cli;

import com.saka.ai.agent.AgentListener;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolCallText;
import com.saka.ai.types.ToolResult;

import java.io.PrintWriter;
import java.util.Map;
import java.util.Objects;

public final class TerminalAgentListener implements AgentListener {

    private static final int MAX_ERROR_LINES = 4;

    private final PrintWriter out;

    private static final String TEST_TOOL = "run_test";

    public TerminalAgentListener(PrintWriter out) {
        this.out = Objects.requireNonNull(out, "out");
    }

    @Override
    public void onAssistantText(String text) {
        if (text == null || text.isBlank())
            return;
        String[] lines = text.strip().split("\\R", -1);
        out.println("⏺ " + lines[0]);
        for (int i = 1; i < lines.length; i++)
            out.println("  " + lines[i]);
        out.flush();
    }

    @Override
    public void onToolCall(ToolCall call) {
        if (TEST_TOOL.equals(call.name()))
            return; // rendered with the result so PASS/FAIL and duration stay on one line
        out.println("› " + ToolCallText.summary(call));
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
        out.println("⚠ " + message);
        out.flush();
    }

    @Override
    public void onError(String message) {
        out.println("✗ " + message);
        out.flush();
    }

    @Override
    public void onToolLimitReached(int limit) {
        out.println("⚠ 已达到单轮工具调用上限 (" + limit + ")，已暂停。输入“继续”可再次推进。");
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

        out.println("› Test(" + command + ") → " + status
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
            out.println("    " + line);
            if (++printed >= MAX_ERROR_LINES) {
                if (lines.length > printed)
                    out.println("    ...");
                break;
            }
        }
        out.flush();
    }
}