package com.saka.ai.cli;

import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}