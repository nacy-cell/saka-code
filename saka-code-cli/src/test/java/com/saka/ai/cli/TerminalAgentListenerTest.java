package com.saka.ai.cli;

import com.saka.ai.agent.AgentPhase;
import com.saka.ai.agent.RetryLimitReport;
import com.saka.ai.agent.ReviewResult;
import com.saka.ai.agent.SpecMismatch;
import com.saka.ai.types.FileDiff;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class TerminalAgentListenerTest {

    private final StringWriter buffer = new StringWriter();
    private final TerminalAgentListener listener = new TerminalAgentListener(new PrintWriter(buffer));

    @Test
    void rendersAgentTextWithPrefix() {
        listener.onAssistantText("first line\nsecond line");

        String output = buffer.toString();
        assertTrue(output.contains("⏺ first line"));
        assertTrue(output.contains("  second line"));
    }

    @Test
    void rendersToolCallSummary() {
        listener.onToolCall(new ToolCall("call_1", "run_shell", Map.of("command", "mvn compile")));
        listener.onToolCall(new ToolCall("call_2", "read_file", Map.of("path", "Service.java")));

        String output = buffer.toString();
        assertTrue(output.contains("› Shell(mvn compile)"));
        assertTrue(output.contains("› Read(Service.java)"));
    }

    @Test
    void rendersVerificationToolSummaries() {
        listener.onToolCall(new ToolCall("call_1", "grep",
                Map.of("pattern", "TODO", "path", "src")));
        listener.onToolCall(new ToolCall("call_2", "list_files",
                Map.of("pattern", "**/*.java")));

        String output = buffer.toString();
        assertTrue(output.contains("› Grep(TODO, src)"));
        assertTrue(output.contains("› ListFiles(**/*.java)"));
    }

    @Test
    void rendersPassingTestOnASingleLineAfterTheResult() {
        ToolCall call = new ToolCall("call_1", "run_test", Map.of("test_class", "HelloTest"));

        listener.onToolCall(call);
        assertEquals("", buffer.toString());

        listener.onToolResult(call, ToolResult.ok("test output", Map.of(
                "command", "mvn test -Dtest=HelloTest",
                "passed", true,
                "timed_out", false,
                "duration_text", "12.3s",
                "tail", "")));

        String output = buffer.toString();
        assertTrue(output.contains("› Test(mvn test -Dtest=HelloTest) → PASS (12.3s)"));
        assertFalse(output.contains("执行失败"));
    }

    @Test
    void rendersFailingTestWithTheLastLines() {
        ToolCall call = new ToolCall("call_1", "run_test", Map.of());

        listener.onToolResult(call, ToolResult.error("long output", Map.of(
                "command", "mvn test",
                "passed", false,
                "timed_out", false,
                "duration_text", "8.0s",
                "tail", "line a\nline b")));

        String output = buffer.toString();
        assertTrue(output.contains("› Test(mvn test) → FAIL (8.0s)"));
        assertTrue(output.contains("    line a"));
        assertTrue(output.contains("    line b"));
    }

    @Test
    void fallsBackToGenericFailureWhenTestMetadataIsMissing() {
        ToolCall call = new ToolCall("call_1", "run_test", Map.of("test_class", "bad name"));

        listener.onToolResult(call, ToolResult.error("Error: Invalid test_class"));

        String output = buffer.toString();
        assertTrue(output.contains("✗ run_test 执行失败"));
        assertTrue(output.contains("Invalid test_class"));
    }

    @Test
    void rendersErrorsAndWarnings() {
        listener.onError("模型调用失败");
        listener.onWarning("日志写入失败");
        listener.onToolLimitReached(10);

        String output = buffer.toString();
        assertTrue(output.contains("✗ 模型调用失败"));
        assertTrue(output.contains("⚠ 日志写入失败"));
        assertTrue(output.contains("上限 (10)"));
    }

    @Test
    void staysQuietForSuccessfulToolResult() {
        listener.onToolResult(new ToolCall("call_1", "read_file", Map.of("path", "x")),
                ToolResult.ok("content"));

        assertFalse(buffer.toString().contains("执行失败"));
    }

    @Test
    void showsFailedToolResult() {
        listener.onToolResult(new ToolCall("call_1", "run_shell", Map.of("command", "mvn compile")),
                ToolResult.error("$ mvn compile\nexit code: 1\nBUILD FAILURE"));

        String output = buffer.toString();
        assertTrue(output.contains("✗ run_shell 执行失败"));
        assertTrue(output.contains("BUILD FAILURE"));
    }

    @Test
    void prefixesOutputWithCurrentPhase() {
        AtomicReference<AgentPhase> phase = new AtomicReference<>(AgentPhase.PLANNING);
        StringWriter outputBuffer = new StringWriter();
        TerminalAgentListener phased = new TerminalAgentListener(
                new PrintWriter(outputBuffer), phase::get);

        phased.onAssistantText("plan first");
        phased.onToolCall(new ToolCall("call_1", "read_file", Map.of("path", "A.java")));
        assertEquals("[规划] ⏺ plan first", outputBuffer.toString().lines().findFirst().orElse(""));
        assertTrue(outputBuffer.toString().contains("[规划] › Read(A.java)"));

        phase.set(AgentPhase.EXECUTING);
        phased.onAssistantText("edit now");
        assertTrue(outputBuffer.toString().contains("[执行] ⏺ edit now"));
    }

    @Test
    void rendersPhaseChangeAndUpdatesFallbackPhase() {
        listener.onPhaseChanged(AgentPhase.PLANNING, AgentPhase.EXECUTING);
        listener.onAssistantText("next");

        String output = buffer.toString();
        assertTrue(output.contains("── 阶段切换: [规划] → [执行] ──"));
        assertTrue(output.contains("[执行] ⏺ next"));
    }

    @Test
    void rendersRetryLimitReport() {
        listener.onPhaseChanged(AgentPhase.PLANNING, AgentPhase.EXECUTING);
        listener.onRetryLimitReached(new RetryLimitReport(
                "修复 DemoTest", "mvn test -Dtest=DemoTest", 3,
                List.of("write_file A.java", "write_file B.java"),
                "expected 1 but was 2\nat DemoTest.java:12"));

        String output = buffer.toString();
        assertTrue(output.contains("[执行] ⚠ run_test 连续失败 3 次，已暂停并等待用户指令。"));
        assertTrue(output.contains("失败任务: 修复 DemoTest"));
        assertTrue(output.contains("最后一次测试: mvn test -Dtest=DemoTest"));
        assertTrue(output.contains("已尝试修复:"));
        assertTrue(output.contains("1. write_file A.java"));
        assertTrue(output.contains("2. write_file B.java"));
        assertTrue(output.contains("最后 30 行输出:"));
        assertTrue(output.contains("    expected 1 but was 2"));
    }

    @Test
    void rendersRetryLimitReportWithNoFixesOrOutput() {
        listener.onRetryLimitReached(new RetryLimitReport("任务", "mvn test", 3, List.of(), ""));

        String output = buffer.toString();
        assertTrue(output.contains("  （无）"));
        assertTrue(output.contains("最后 30 行输出:"));
        assertTrue(output.contains("  （无输出）"));
    }

    @Test
    void rendersSpecMismatchPromptAndResolution() {
        listener.onSpecMismatch(new SpecMismatch(
                "GET /health 返回 ok", "返回 404", "HealthController.java:12"));
        listener.onSpecSyncDecision(true);
        listener.onSpecUpdated("specs/current.md");
        listener.onSpecSyncDecision(false);

        String output = buffer.toString();
        assertTrue(output.contains("[规划] ⚠ Reverse Sync：发现代码与 Spec 不一致"));
        assertTrue(output.contains("Spec 描述: GET /health 返回 ok"));
        assertTrue(output.contains("实际发现: 返回 404（HealthController.java:12）"));
        assertTrue(output.contains("是否更新 Spec？(y/n)"));
        assertTrue(output.contains("[规划] ✓ 已确认更新 Spec。"));
        assertTrue(output.contains("[规划] ✓ Spec 已更新: specs/current.md"));
        assertTrue(output.contains("[规划] ✓ 已拒绝更新 Spec，保持 Spec 不变。"));
    }

    @Test
    void rendersDiffPreviewAndReadsApproval() {
        StringWriter previewBuffer = new StringWriter();
        TerminalAgentListener approving = new TerminalAgentListener(
                new PrintWriter(previewBuffer), null, () -> "y");
        FileDiff diff = new FileDiff("Service.java",
                "--- a/Service.java\n+++ b/Service.java\n@@ -1,1 +1,1 @@\n-old\n+new\n",
                12, 3);

        assertTrue(approving.approve(diff));
        String output = previewBuffer.toString();
        assertTrue(output.contains("─── 待修改：Service.java ───"));
        assertTrue(output.contains("+ 12 行 / - 3 行"));
        assertTrue(output.contains("-old"));
        assertTrue(output.contains("+new"));
        assertTrue(output.contains("批准？(y/n)"));

        StringWriter rejectBuffer = new StringWriter();
        TerminalAgentListener rejecting = new TerminalAgentListener(
                new PrintWriter(rejectBuffer), null, () -> "n");
        assertFalse(rejecting.approve(diff));
    }

    @Test
    void foldsDiffPreviewAfterFortyLines() {
        StringBuilder unified = new StringBuilder();
        for (int i = 1; i <= 50; i++)
            unified.append('+').append("line").append(i).append('\n');
        FileDiff diff = new FileDiff("Big.java", unified.toString(), 50, 0);
        StringWriter previewBuffer = new StringWriter();
        TerminalAgentListener approving = new TerminalAgentListener(
                new PrintWriter(previewBuffer), null, () -> "yes");

        assertTrue(approving.approve(diff));
        String output = previewBuffer.toString();
        assertTrue(output.contains("已折叠 10 行，共 50 行"));
        assertTrue(output.contains("+line40"));
        assertFalse(output.contains("+line41"));
    }

    @Test
    void rendersEditSummariesFromMetadata() {
        listener.onToolCall(new ToolCall("call_0", "write_file", Map.of("path", "Service.java")));
        assertEquals("", buffer.toString());

        listener.onToolResult(new ToolCall("call_1", "write_file", Map.of("path", "Service.java")),
                ToolResult.ok("written", Map.of("changes", List.of(change("Service.java", 12, 3, "applied")))));
        listener.onToolResult(new ToolCall("call_2", "replace_text", Map.of("path", "Service.java")),
                ToolResult.ok("replaced", Map.of("changes", List.of(change("Service.java", 2, 1, "applied")))));

        String output = buffer.toString();
        assertTrue(output.contains("[规划] › Write(Service.java) +12 -3"));
        assertTrue(output.contains("[规划] › Edit(Service.java) +2 -1"));
    }

    @Test
    void rendersRejectedAndFailedEdits() {
        Map<String, Object> rejected = change("B.java", 1, 0, "rejected");
        listener.onToolResult(new ToolCall("call_1", "replace_text", Map.of("path", "B.java")),
                ToolResult.error("rejected", Map.of("rejected", true, "changes", List.of(rejected))));

        String rejectOutput = buffer.toString();
        assertTrue(rejectOutput.contains("✗ 已拒绝修改: B.java（未写入）"));
        assertFalse(rejectOutput.contains("replace_text 执行失败"));

        Map<String, Object> applied = change("A.java", 2, 1, "applied");
        Map<String, Object> failedEdit = new LinkedHashMap<>();
        failedEdit.put("index", 2);
        failedEdit.put("path", "C.java");
        failedEdit.put("status", "error");
        failedEdit.put("error", "old_text matched 0 times");
        listener.onToolResult(new ToolCall("call_2", "edit_multiple", Map.of()),
                ToolResult.error("partial", Map.of(
                        "changes", List.of(applied),
                        "edits", List.of(failedEdit))));

        String output = buffer.toString();
        assertTrue(output.contains("› Edit(A.java) +2 -1"));
        assertTrue(output.contains("✗ edit 2 (C.java): old_text matched 0 times"));
    }

    @Test
    void rendersReviewResults() {
        listener.onReviewResult(ReviewResult.parse("✓ 合规"));
        listener.onReviewResult(ReviewResult.parse("✗ 越界：Service.java:12 — 超出 Spec"));

        String output = buffer.toString();
        assertTrue(output.contains("── 审查子 Agent ──"));
        assertTrue(output.contains("[规划] ✓ 合规"));
        assertTrue(output.contains("[规划] ✗ 越界：Service.java:12 — 超出 Spec"));
    }

    private static Map<String, Object> change(String path, int added, int removed, String status) {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("path", path);
        change.put("added", added);
        change.put("removed", removed);
        change.put("status", status);
        return change;
    }
}