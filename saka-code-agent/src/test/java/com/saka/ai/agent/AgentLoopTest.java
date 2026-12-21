package com.saka.ai.agent;

import com.saka.ai.model.ChatResponse;
import com.saka.ai.model.LlmClient;
import com.saka.ai.session.SessionLogger;
import com.saka.ai.tools.Tool;
import com.saka.ai.tools.ToolRegistry;
import com.saka.ai.types.Message;
import com.saka.ai.types.ModelException;
import com.saka.ai.types.Role;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import com.saka.ai.types.ToolSpec;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentLoopTest {

    @Test
    void executesToolThenReturnsFinalAnswer() {
        ToolCall call = new ToolCall("call_1", "echo", Map.of("value", "hi"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(call)));
        llm.add(new ChatResponse("done", List.of()));
        RecordingLogger logger = new RecordingLogger();
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(echoTool())), logger,
                listener, "system prompt");
        loop.runUserTurn("go");

        List<Message> history = loop.history();
        assertEquals(5, history.size());
        assertEquals(Role.SYSTEM, history.get(0).role());
        assertEquals("system prompt", history.get(0).content());
        assertEquals(Role.USER, history.get(1).role());
        assertEquals(Role.ASSISTANT, history.get(2).role());
        assertEquals(1, history.get(2).toolCalls().size());
        assertEquals(Role.TOOL, history.get(3).role());
        assertEquals("call_1", history.get(3).toolCallId());
        assertEquals("echo:hi", history.get(3).content());
        assertEquals(Role.ASSISTANT, history.get(4).role());
        assertEquals("done", history.get(4).content());

        assertEquals(2, llm.calls.size());
        assertEquals(4, llm.calls.get(1).size());
        assertEquals(Role.TOOL, llm.calls.get(1).get(3).role());

        assertEquals(List.of("done"), listener.texts);
        assertEquals(1, listener.toolCalls.size());
        assertEquals(1, listener.toolResults.size());
        assertFalse(listener.toolResults.get(0).error());
        assertTrue(listener.errors.isEmpty());
        assertTrue(logger.events.contains("tool:echo:false"));
    }

    @Test
    void injectsMultipleSystemMessagesInOrder() {
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse("done", List.of()));
        RecordingLogger logger = new RecordingLogger();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(echoTool())), logger,
                new RecordingListener(), List.of("base prompt", "project memory", "task spec"));
        loop.runUserTurn("go");

        List<Message> history = loop.history();
        assertEquals(5, history.size());
        assertEquals(Role.SYSTEM, history.get(0).role());
        assertEquals("base prompt", history.get(0).content());
        assertEquals(Role.SYSTEM, history.get(1).role());
        assertEquals("project memory", history.get(1).content());
        assertEquals(Role.SYSTEM, history.get(2).role());
        assertEquals("task spec", history.get(2).content());
        assertEquals(Role.USER, history.get(3).role());
        assertEquals(4, llm.calls.get(0).size());
    }

    @Test
    void stopsAfterTenToolCallsPerTurn() {
        AtomicInteger executions = new AtomicInteger();
        Tool countingTool = new Tool() {
            @Override
            public String name() {
                return "count";
            }

            @Override
            public String description() {
                return "counts";
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of();
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                executions.incrementAndGet();
                return ToolResult.ok("ok");
            }
        };
        LlmClient loopingLlm = (messages, specs) -> new ChatResponse(null,
                List.of(new ToolCall("call_" + messages.size(), "count", Map.of())));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(loopingLlm, new ToolRegistry(List.of(countingTool)),
                new RecordingLogger(), listener, "system");
        loop.runUserTurn("loop forever");

        assertEquals(AgentLoop.MAX_TOOL_CALLS_PER_TURN, executions.get());
        assertEquals(AgentLoop.MAX_TOOL_CALLS_PER_TURN, listener.limit);
        assertTrue(listener.errors.isEmpty());

        Message last = loop.history().get(loop.history().size() - 1);
        assertEquals(Role.TOOL, last.role());
        assertTrue(last.content().contains("limit"));
    }

    @Test
    void reportsModelFailureWithoutAddingAssistantMessage() {
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.fail(new ModelException("boom"));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(echoTool())),
                new RecordingLogger(), listener, "system");
        loop.runUserTurn("hi");

        assertEquals(1, listener.errors.size());
        assertTrue(listener.errors.get(0).contains("boom"));
        assertEquals(2, loop.history().size());
        assertEquals(Role.SYSTEM, loop.history().get(0).role());
        assertEquals(Role.USER, loop.history().get(1).role());
    }

    @Test
    void feedsToolFailureBackToTheModel() {
        Tool failingTool = new Tool() {
            @Override
            public String name() {
                return "failing";
            }

            @Override
            public String description() {
                return "always fails";
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of();
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                throw new ToolException("nope");
            }
        };
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_1", "failing", Map.of()))));
        llm.add(new ChatResponse("recovered", List.of()));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(failingTool)),
                new RecordingLogger(), listener, "system");
        loop.runUserTurn("try");

        Message toolMessage = loop.history().get(3);
        assertEquals(Role.TOOL, toolMessage.role());
        assertEquals("Error: nope", toolMessage.content());
        assertTrue(listener.toolResults.get(0).error());
        assertEquals(List.of("recovered"), listener.texts);
    }

    @Test
    void survivesSessionLoggerFailure() {
        SessionLogger failingLogger = new SessionLogger() {
            @Override
            public Path path() {
                return Path.of("unused.jsonl");
            }

            @Override
            public void logMessage(Message message) {
                throw new UncheckedIOException(new java.io.IOException("disk full"));
            }

            @Override
            public void logToolResult(ToolCall call, ToolResult result) {
                throw new UncheckedIOException(new java.io.IOException("disk full"));
            }

            @Override
            public void close() {
            }
        };
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(echoTool())),
                failingLogger, listener, "system");
        loop.runUserTurn("hi");

        assertEquals(List.of("done"), listener.texts);
        assertFalse(listener.warnings.isEmpty());
    }

    private static Tool echoTool() {
        return new Tool() {
            @Override
            public String name() {
                return "echo";
            }

            @Override
            public String description() {
                return "echoes the value argument";
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of("type", "object");
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                return ToolResult.ok("echo:" + arguments.get("value"));
            }
        };
    }

    private static final class ScriptedLlmClient implements LlmClient {

        private final Deque<Object> script = new ArrayDeque<>();
        private final List<List<Message>> calls = new ArrayList<>();

        void add(ChatResponse response) {
            script.addLast(response);
        }

        void fail(RuntimeException exception) {
            script.addLast(exception);
        }

        @Override
        public ChatResponse chat(List<Message> messages, List<ToolSpec> tools) {
            calls.add(List.copyOf(messages));
            Object next = script.pollFirst();
            if (next == null) {
                throw new AssertionError("No scripted response left");
            }
            if (next instanceof RuntimeException exception) {
                throw exception;
            }
            return (ChatResponse) next;
        }
    }

    private static final class RecordingLogger implements SessionLogger {

        private final List<String> events = new ArrayList<>();

        @Override
        public Path path() {
            return Path.of("memory.jsonl");
        }

        @Override
        public void logMessage(Message message) {
            events.add("msg:" + message.role().wireName());
        }

        @Override
        public void logToolResult(ToolCall call, ToolResult result) {
            events.add("tool:" + call.name() + ":" + result.error());
        }

        @Override
        public void close() {
        }
    }

    private static final class RecordingListener implements AgentListener {

        private final List<String> texts = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final List<ToolCall> toolCalls = new ArrayList<>();
        private final List<ToolResult> toolResults = new ArrayList<>();
        private int limit;

        @Override
        public void onAssistantText(String text) {
            texts.add(text);
        }

        @Override
        public void onToolCall(ToolCall call) {
            toolCalls.add(call);
        }

        @Override
        public void onToolResult(ToolCall call, ToolResult result) {
            toolResults.add(result);
        }

        @Override
        public void onWarning(String message) {
            warnings.add(message);
        }

        @Override
        public void onError(String message) {
            errors.add(message);
        }

        @Override
        public void onToolLimitReached(int limit) {
            this.limit = limit;
        }
    }
}