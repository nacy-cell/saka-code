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
import org.junit.jupiter.api.io.TempDir;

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

    @TempDir
    Path tempDir;

    @Test
    void executesToolThenReturnsFinalAnswer() {
        ToolCall call = new ToolCall("call_1", "echo", Map.of("value", "hi"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(call)));
        llm.add(new ChatResponse("done", List.of()));
        RecordingLogger logger = new RecordingLogger();
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(echoTool())), logger,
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

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(echoTool())), logger,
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

        AgentLoop loop = newLoop(loopingLlm, new ToolRegistry(List.of(countingTool)),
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

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(echoTool())),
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

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(failingTool)),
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

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(echoTool())),
                failingLogger, listener, "system");
        loop.runUserTurn("hi");

        assertEquals(List.of("done"), listener.texts);
        assertFalse(listener.warnings.isEmpty());
    }

    @Test
    void startsInPlanningAndRejectsMutatingTools() {
        AtomicInteger writes = new AtomicInteger();
        Tool writeFile = namedTool("write_file", ToolResult.ok("written"), writes);
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "write_file", Map.of("path", "A.java")))));
        llm.add(new ChatResponse("need confirmation", List.of()));
        RecordingListener listener = new RecordingListener();
        RecordingLogger logger = new RecordingLogger();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(writeFile)), logger,
                listener, "system");
        loop.runUserTurn("create A.java");

        assertEquals(AgentPhase.PLANNING, loop.phase());
        assertEquals(0, writes.get());
        assertEquals(1, listener.toolResults.size());
        assertTrue(listener.toolResults.get(0).error());
        assertTrue(listener.toolResults.get(0).content().contains("[规划]"));
        assertTrue(listener.phaseChanges.isEmpty());
        assertEquals(List.of("need confirmation"), listener.texts);
    }

    @Test
    void executionConfirmationSwitchesToExecutingAndUnlocksTools() {
        AtomicInteger writes = new AtomicInteger();
        Tool writeFile = namedTool("write_file", ToolResult.ok("written"), writes);
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "write_file", Map.of("path", "A.java")))));
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();
        RecordingLogger logger = new RecordingLogger();
        PhaseStateMachine phases = new PhaseStateMachine();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(writeFile)), logger,
                listener, List.of("system"), phases);
        loop.runUserTurn("执行");

        assertEquals(AgentPhase.EXECUTING, loop.phase());
        assertEquals(1, writes.get());
        assertEquals(List.of(new PhaseStateMachine.Transition(AgentPhase.PLANNING, AgentPhase.EXECUTING)),
                listener.phaseChanges);
        assertEquals(5, loop.history().size());
        assertTrue(logger.events.contains("msg:system"));
        assertTrue(listener.errors.isEmpty());
    }

    @Test
    void passingTestMovesToVerifyingAndBlocksWrites() {
        AtomicInteger writes = new AtomicInteger();
        Tool writeFile = namedTool("write_file", ToolResult.ok("written"), writes);
        Tool runTest = namedTool("run_test",
                ToolResult.ok("PASS", Map.of("passed", true)), new AtomicInteger());
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_1", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "A.java")))));
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(writeFile, runTest)),
                new RecordingLogger(), listener, List.of("system"), phases);
        loop.runUserTurn("verify");

        assertEquals(AgentPhase.VERIFYING, loop.phase());
        assertEquals(0, writes.get());
        assertEquals(2, listener.toolResults.size());
        assertFalse(listener.toolResults.get(0).error());
        assertTrue(listener.toolResults.get(1).error());
        assertTrue(listener.toolResults.get(1).content().contains("[验证]"));
        assertEquals(List.of(new PhaseStateMachine.Transition(AgentPhase.EXECUTING, AgentPhase.VERIFYING)),
                listener.phaseChanges);
    }

    @Test
    void failedTestReturnsFromVerifyingToExecuting() {
        AtomicInteger writes = new AtomicInteger();
        Tool writeFile = namedTool("write_file", ToolResult.ok("written"), writes);
        Tool runTest = namedTool("run_test",
                ToolResult.error("FAIL", Map.of("passed", false)), new AtomicInteger());
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_1", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "A.java")))));
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.VERIFYING);

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(writeFile, runTest)),
                new RecordingLogger(), listener, List.of("system"), phases);
        loop.runUserTurn("fix");

        assertEquals(AgentPhase.EXECUTING, loop.phase());
        assertEquals(1, writes.get());
        assertEquals(List.of(new PhaseStateMachine.Transition(AgentPhase.VERIFYING, AgentPhase.EXECUTING)),
                listener.phaseChanges);
    }

    @Test
    void pausesAfterThreeConsecutiveTestFailures() {
        AtomicInteger testRuns = new AtomicInteger();
        Tool writeFile = namedTool("write_file", ToolResult.ok("written"), new AtomicInteger());
        Tool runTest = namedTool("run_test", ToolResult.error("test failed", Map.of(
                        "passed", false,
                        "command", "mvn test -Dtest=DemoTest",
                        "tail_30", "AssertionFailedError: expected 1 but was 2\n  at DemoTest.java:12")),
                testRuns);
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_1", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "A.java")))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_3", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_4", "write_file", Map.of("path", "B.java")))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_5", "run_test", Map.of()))));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        AgentLoop loop = new AgentLoop(llm,
                new ToolRegistry(List.of(writeFile, runTest)),
                new RecordingLogger(), listener, List.of("system"), phases);
        loop.runUserTurn("fix failing tests");

        assertEquals(5, llm.calls.size());
        assertEquals(3, testRuns.get());
        assertEquals(1, listener.retryReports.size());
        RetryLimitReport report = listener.retryReports.get(0);
        assertEquals("fix failing tests", report.task());
        assertEquals("mvn test -Dtest=DemoTest", report.testCommand());
        assertEquals(3, report.failures());
        assertEquals(List.of("write_file A.java", "write_file B.java"), report.attemptedFixes());
        assertTrue(report.tailOutput().contains("DemoTest.java:12"));
        assertEquals(AgentPhase.EXECUTING, loop.phase());
        assertTrue(listener.errors.isEmpty());
    }

    @Test
    void doesNotPauseWhenFailuresAreNotConsecutive() {
        ToolResult fail = ToolResult.error("failed", Map.of("passed", false, "command", "mvn test"));
        ToolResult pass = ToolResult.ok("passed", Map.of("passed", true, "command", "mvn test"));
        Tool runTest = sequencingTool("run_test", List.of(fail, fail, pass, fail, fail), new AtomicInteger());
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_1", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_2", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_3", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_4", "run_test", Map.of()))));
        llm.add(new ChatResponse(null, List.of(new ToolCall("call_5", "run_test", Map.of()))));
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = newLoop(llm, new ToolRegistry(List.of(runTest)),
                new RecordingLogger(), listener, "system");
        loop.runUserTurn("fix");

        assertTrue(listener.retryReports.isEmpty());
        assertEquals(List.of("done"), listener.texts);
    }

    @Test
    void specMismatchPausesUntilUserConfirmsUpdate() {
        Path specFile = tempDir.resolve("specs/current.md");
        List<String> writes = new ArrayList<>();
        Tool reportTool = namedTool("report_spec_mismatch",
                ToolResult.ok("reported", Map.of(
                        "spec_mismatch", true,
                        "spec", "GET /health 返回 ok",
                        "actual", "返回 404",
                        "location", "HealthController.java:12")),
                new AtomicInteger());
        Tool writeFile = argsTool("write_file", "path", writes, ToolResult.ok("written"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "report_spec_mismatch", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "src/A.java")))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_3", "write_file", Map.of("path", "specs/current.md")))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_4", "write_file", Map.of("path", "src/A.java")))));
        llm.add(new ChatResponse("done", List.of()));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(reportTool, writeFile)),
                new RecordingLogger(), listener, List.of("system"), tempDir, specFile, phases);
        loop.runUserTurn("implement feature");

        assertEquals(1, listener.specMismatches.size());
        assertEquals("GET /health 返回 ok", listener.specMismatches.get(0).spec());
        assertEquals("HealthController.java:12", listener.specMismatches.get(0).location());
        assertEquals(1, llm.calls.size());
        assertTrue(writes.isEmpty());

        loop.runUserTurn("maybe");

        assertEquals(1, llm.calls.size());
        assertEquals(1, listener.warnings.size());
        assertTrue(writes.isEmpty());

        loop.runUserTurn("y");

        assertEquals(5, llm.calls.size());
        assertEquals(List.of("specs/current.md", "src/A.java"), writes);
        assertEquals(List.of(true), listener.specSyncDecisions);
        assertEquals(List.of("specs/current.md"), listener.specUpdated);
        assertEquals(List.of("done"), listener.texts);
        assertEquals(4, listener.toolResults.size());
        assertTrue(listener.toolResults.get(1).error());
        assertTrue(listener.toolResults.get(1).content().contains("必须先使用 write_file 更新"));
        assertFalse(listener.toolResults.get(2).error());
        assertFalse(listener.toolResults.get(3).error());
        assertTrue(listener.errors.isEmpty());
    }

    @Test
    void rejectingSpecUpdateKeepsSpecLocked() {
        Path specFile = tempDir.resolve("specs/current.md");
        List<String> writes = new ArrayList<>();
        Tool reportTool = namedTool("report_spec_mismatch",
                ToolResult.ok("reported", Map.of(
                        "spec_mismatch", true,
                        "spec", "s",
                        "actual", "a",
                        "location", "Foo.java:1")),
                new AtomicInteger());
        Tool writeFile = argsTool("write_file", "path", writes, ToolResult.ok("written"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "report_spec_mismatch", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "specs/current.md")))));
        llm.add(new ChatResponse("kept spec", List.of()));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(reportTool, writeFile)),
                new RecordingLogger(), listener, List.of("system"), tempDir, specFile, phases);
        loop.runUserTurn("task");
        loop.runUserTurn("n");

        assertTrue(writes.isEmpty());
        assertEquals(List.of(false), listener.specSyncDecisions);
        assertTrue(listener.toolResults.get(1).error());
        assertTrue(listener.toolResults.get(1).content().contains("Reverse Sync"));
        assertEquals(List.of("kept spec"), listener.texts);
    }

    @Test
    void confirmedSpecUpdateCanWriteSpecWhilePlanning() {
        Path specFile = tempDir.resolve("specs/current.md");
        List<String> writes = new ArrayList<>();
        Tool reportTool = namedTool("report_spec_mismatch",
                ToolResult.ok("reported", Map.of(
                        "spec_mismatch", true,
                        "spec", "s",
                        "actual", "a",
                        "location", "Foo.java:1")),
                new AtomicInteger());
        Tool writeFile = argsTool("write_file", "path", writes, ToolResult.ok("written"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "report_spec_mismatch", Map.of()))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_2", "write_file", Map.of("path", "specs/current.md")))));
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_3", "write_file", Map.of("path", "src/A.java")))));
        llm.add(new ChatResponse("spec updated", List.of()));
        RecordingListener listener = new RecordingListener();

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(reportTool, writeFile)),
                new RecordingLogger(), listener, List.of("system"), tempDir, specFile,
                new PhaseStateMachine());
        loop.runUserTurn("plan feature");
        loop.runUserTurn("y");

        assertEquals(List.of("specs/current.md"), writes);
        assertEquals(AgentPhase.PLANNING, loop.phase());
        assertEquals(3, listener.toolResults.size());
        assertTrue(listener.toolResults.get(2).error());
        assertTrue(listener.toolResults.get(2).content().contains("[规划]"));
    }

    @Test
    void blocksDirectSpecWriteWithoutReverseSync() {
        Path specFile = tempDir.resolve("specs/current.md");
        List<String> writes = new ArrayList<>();
        Tool writeFile = argsTool("write_file", "path", writes, ToolResult.ok("written"));
        ScriptedLlmClient llm = new ScriptedLlmClient();
        llm.add(new ChatResponse(null, List.of(
                new ToolCall("call_1", "write_file", Map.of("path", "specs/current.md")))));
        llm.add(new ChatResponse("blocked", List.of()));
        RecordingListener listener = new RecordingListener();
        PhaseStateMachine phases = new PhaseStateMachine(AgentPhase.EXECUTING);

        AgentLoop loop = new AgentLoop(llm, new ToolRegistry(List.of(writeFile)),
                new RecordingLogger(), listener, List.of("system"), tempDir, specFile, phases);
        loop.runUserTurn("update spec");

        assertTrue(writes.isEmpty());
        assertTrue(listener.toolResults.get(0).error());
        assertTrue(listener.toolResults.get(0).content().contains("Reverse Sync"));
    }

    private static AgentLoop newLoop(LlmClient llm, ToolRegistry tools, SessionLogger logger,
                                     AgentListener listener, List<String> prompts) {
        return new AgentLoop(llm, tools, logger, listener, prompts,
                new PhaseStateMachine(AgentPhase.EXECUTING));
    }

    private static AgentLoop newLoop(LlmClient llm, ToolRegistry tools, SessionLogger logger,
                                     AgentListener listener, String prompt) {
        return newLoop(llm, tools, logger, listener, List.of(prompt));
    }

    private static Tool argsTool(String name, String argKey, List<String> recorded, ToolResult result) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of("type", "object");
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                recorded.add(String.valueOf(arguments.get(argKey)));
                return result;
            }
        };
    }

    private static Tool sequencingTool(String name, List<ToolResult> results, AtomicInteger executions) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of("type", "object");
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                int index = executions.getAndIncrement();
                return results.get(Math.min(index, results.size() - 1));
            }
        };
    }

    private static Tool namedTool(String name, ToolResult result, AtomicInteger executions) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of("type", "object");
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                executions.incrementAndGet();
                return result;
            }
        };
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
        private final List<PhaseStateMachine.Transition> phaseChanges = new ArrayList<>();
        private final List<RetryLimitReport> retryReports = new ArrayList<>();
        private final List<SpecMismatch> specMismatches = new ArrayList<>();
        private final List<Boolean> specSyncDecisions = new ArrayList<>();
        private final List<String> specUpdated = new ArrayList<>();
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

        @Override
        public void onPhaseChanged(AgentPhase from, AgentPhase to) {
            phaseChanges.add(new PhaseStateMachine.Transition(from, to));
        }

        @Override
        public void onRetryLimitReached(RetryLimitReport report) {
            retryReports.add(report);
        }

        @Override
        public void onSpecMismatch(SpecMismatch mismatch) {
            specMismatches.add(mismatch);
        }

        @Override
        public void onSpecSyncDecision(boolean updateSpec) {
            specSyncDecisions.add(updateSpec);
        }

        @Override
        public void onSpecUpdated(String path) {
            specUpdated.add(path);
        }
    }
}