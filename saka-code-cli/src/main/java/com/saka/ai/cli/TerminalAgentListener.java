package com.saka.ai.cli;

import com.saka.ai.agent.*;
import com.saka.ai.types.*;

import java.io.PrintWriter;
import java.util.*;
import java.util.function.Supplier;

public final class TerminalAgentListener implements AgentListener, ChangeApprover {

    public static final int MAX_DIFF_PREVIEW_LINES = 40;

    private static final int MAX_ERROR_LINES = 4;
    private static final String TEST_TOOL = "run_test";
    private static final Set<String> EDIT_TOOLS = Set.of("write_file", "replace_text", "edit_multiple");

    private final PrintWriter out;
    private final Supplier<AgentPhase> phaseSupplier;
    private final Supplier<String> confirmSupplier;
    private AgentPhase fallbackPhase = AgentPhase.PLANNING;

    public TerminalAgentListener(PrintWriter out) {
        this(out, null, () -> "n");
    }

    public TerminalAgentListener(PrintWriter out, Supplier<AgentPhase> phaseSupplier) {
        this(out, phaseSupplier, () -> "n");
    }

    public TerminalAgentListener(PrintWriter out, Supplier<AgentPhase> phaseSupplier,
                                 Supplier<String> confirmSupplier) {
        this.out = Objects.requireNonNull(out, "out");
        this.phaseSupplier = phaseSupplier;
        this.confirmSupplier = Objects.requireNonNull(confirmSupplier, "confirmSupplier");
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

    @Override
    public void onToolCall(ToolCall call) {
        if (TEST_TOOL.equals(call.name()) || EDIT_TOOLS.contains(call.name()))
            return;
        out.println(prefix() + " › " + ToolCallText.summary(call));
        out.flush();
    }

    @Override
    public void onToolResult(ToolCall call, ToolResult result) {
        if (TEST_TOOL.equals(call.name())) {
            renderTestResult(call, result);
            return;
        }
        if (EDIT_TOOLS.contains(call.name()) && renderEditResult(call, result))
            return;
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

    @Override
    public void onSpecMismatch(SpecMismatch mismatch) {
        out.println(prefix() + " ⚠ Reverse Sync：发现代码与 Spec 不一致");
        out.println("  Spec 描述: " + mismatch.spec());
        out.println("  实际发现: " + mismatch.actual() + "（" + mismatch.location() + "）");
        out.println("  是否更新 Spec？(y/n)");
        out.flush();
    }

    @Override
    public void onSpecSyncDecision(boolean updateSpec) {
        out.println(prefix() + (updateSpec
                ? " ✓ 已确认更新 Spec。"
                : " ✓ 已拒绝更新 Spec，保持 Spec 不变。"));
        out.flush();
    }

    @Override
    public void onSpecUpdated(String path) {
        out.println(prefix() + " ✓ Spec 已更新: " + path);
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

    @Override
    public void onReviewResult(ReviewResult result) {
        out.println("── 审查子 Agent ──");
        if (result.compliant()) {
            out.println(prefix() + " ✓ 合规");
        } else {
            for (ReviewViolation violation : result.violations())
                out.println(prefix() + " " + violation.display());
        }
        out.flush();
    }

    @Override
    public boolean approve(FileDiff diff) {
        out.println("─── 待修改：" + diff.path() + " ───");
        out.println("+ " + diff.addedLines() + " 行 / - " + diff.removedLines() + " 行");
        List<String> lines = diff.unifiedDiff().isEmpty()
                ? List.of()
                : diff.unifiedDiff().lines().toList();
        int shown = Math.min(lines.size(), MAX_DIFF_PREVIEW_LINES);
        for (int i = 0; i < shown; i++)
            out.println(lines.get(i));
        if (lines.size() > MAX_DIFF_PREVIEW_LINES)
            out.println("...（已折叠 " + (lines.size() - MAX_DIFF_PREVIEW_LINES)
                    + " 行，共 " + lines.size() + " 行）");
        out.println("批准？(y/n)");
        out.flush();
        return isApproval(confirmSupplier.get());
    }

    private boolean renderEditResult(ToolCall call, ToolResult result) {
        Object rawChanges = result.metadata().get("changes");
        if (!(rawChanges instanceof List<?> changes) || changes.isEmpty())
            return false;

        for (Object item : changes) {
            if (!(item instanceof Map<?, ?> change))
                continue;
            String path = change.get("path") instanceof String text ? text : "?";
            String status = change.get("status") instanceof String text ? text : "";
            int added = change.get("added") instanceof Number number ? number.intValue() : 0;
            int removed = change.get("removed") instanceof Number number ? number.intValue() : 0;
            switch (status) {
                case "rejected" -> out.println(prefix() + " ✗ 已拒绝修改: " + path + "（未写入）");
                case "error" -> out.println(prefix() + " ✗ 修改失败: " + path);
                case "applied" -> {
                    String label = "write_file".equals(call.name()) ? "Write" : "Edit";
                    out.println(prefix() + " › " + label + "(" + path + ") +" + added + " -" + removed);
                }
            }
        }

        Object rawEdits = result.metadata().get("edits");
        if (rawEdits instanceof List<?> edits) {
            for (Object item : edits) {
                if (!(item instanceof Map<?, ?> edit))
                    continue;
                if (!"error".equals(edit.get("status")))
                    continue;
                String path = edit.get("path") instanceof String text ? text : "?";
                String error = edit.get("error") instanceof String text ? text : "未知错误";
                out.println("  ✗ edit " + edit.get("index") + " (" + path + "): " + error);
            }
        }
        out.flush();
        return true;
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

    private static boolean isApproval(String answer) {
        if (answer == null)
            return false;
        String normalized = answer.strip().toLowerCase(Locale.ROOT);
        return "y".equals(normalized) || "yes".equals(normalized)
                || "是".equals(normalized) || "批准".equals(normalized);
    }

}