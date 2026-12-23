package com.saka.ai.agent;

import com.saka.ai.model.ChatResponse;
import com.saka.ai.model.LlmClient;
import com.saka.ai.session.SessionLogger;
import com.saka.ai.tools.ToolRegistry;
import com.saka.ai.types.*;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;

public final class AgentLoop {

    public static final int MAX_TOOL_CALLS_PER_TURN = 30;
    public static final int MAX_CONSECUTIVE_TEST_FAILURES = 3;
    public static final int RETRY_REPORT_TAIL_LINES = 30;

    private static final Set<String> SYNC_UPDATE_TOKENS = Set.of(
            "y", "yes", "是", "确认", "确认更新", "更新", "更新spec", "更新 spec",
            "更新specs/current.md", "更新 specs/current.md", "同意", "更新spec文件");
    private static final Set<String> SYNC_REJECT_TOKENS = Set.of(
            "n", "no", "否", "不", "拒绝", "不更新", "不更新spec", "不更新 spec",
            "保持", "不改", "保持原样", "保持spec不变", "保持 spec 不变");

    private final LlmClient llmClient;
    private final ToolRegistry tools;
    private final SessionLogger sessionLogger;
    private final AgentListener listener;
    private final Path workingDirectory;
    private final Path specFile;
    private final List<Message> history = new ArrayList<>();
    private final PhaseStateMachine phases;
    private String currentTask = "";
    private int consecutiveTestFailures = 0;
    private final List<String> attemptedFixes = new ArrayList<>();
    private SpecMismatch pendingSpecMismatch;
    private boolean specUpdatePending = false;

    public AgentLoop(LlmClient llmClient,
                     ToolRegistry tools,
                     SessionLogger sessionLogger,
                     AgentListener listener,
                     String systemPrompt) {
        this(llmClient, tools, sessionLogger, listener,
                List.of(Objects.requireNonNull(systemPrompt, "systemPrompt")));
    }

    public AgentLoop(LlmClient llmClient,
                     ToolRegistry tools,
                     SessionLogger sessionLogger,
                     AgentListener listener,
                     List<String> systemPrompts) {
        this(llmClient, tools, sessionLogger, listener, systemPrompts, new PhaseStateMachine());
    }

    public AgentLoop(LlmClient llmClient,
                     ToolRegistry tools,
                     SessionLogger sessionLogger,
                     AgentListener listener,
                     List<String> systemPrompts,
                     PhaseStateMachine phases) {
        this(llmClient, tools, sessionLogger, listener, systemPrompts,
                defaultWorkingDirectory(),
                defaultWorkingDirectory().resolve("specs/current.md"),
                phases);
    }

    public AgentLoop(LlmClient llmClient,
                     ToolRegistry tools,
                     SessionLogger sessionLogger,
                     AgentListener listener,
                     List<String> systemPrompts,
                     Path workingDirectory,
                     Path specFile,
                     PhaseStateMachine phases) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.sessionLogger = Objects.requireNonNull(sessionLogger, "sessionLogger");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.phases = Objects.requireNonNull(phases, "phases");
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory")
                .toAbsolutePath().normalize();
        this.specFile = specFile == null ? null : specFile.toAbsolutePath().normalize();

        List<String> prompts = List.copyOf(Objects.requireNonNull(systemPrompts, "systemPrompts"));
        if (prompts.isEmpty())
            throw new IllegalArgumentException("systemPrompts must not be empty");
        for (String prompt : prompts) {
            Message system = Message.system(Objects.requireNonNull(prompt, "systemPrompt"));
            history.add(system);
            persist(system);
        }
    }

    public void runUserTurn(String input) {
        if (input == null || input.isBlank())
            return;

        if (pendingSpecMismatch != null) {
            SyncDecision decision = parseSyncDecision(input);
            if (decision == SyncDecision.UNKNOWN) {
                persist(Message.user(input));
                persist(Message.system("[Reverse Sync] 等待用户确认是否更新 Spec；请回复 y 或 n。"));
                listener.onWarning("请回复 y（确认更新 Spec）或 n（保持 Spec 不变）；当前等待 Reverse Sync 确认。");
                return;
            }
            Message user = Message.user(input);
            history.add(user);
            persist(user);
            SpecMismatch mismatch = pendingSpecMismatch;
            pendingSpecMismatch = null;
            if (decision == SyncDecision.UPDATE) {
                specUpdatePending = true;
                persist(Message.system("[Reverse Sync] 用户已确认更新 Spec（Spec 描述：" + mismatch.spec()
                        + "；实际发现：" + mismatch.actual() + "（" + mismatch.location() + "））。"
                        + "必须先使用 write_file 更新 " + specDisplayPath() + "，使其与代码实际发现一致。"));
                listener.onSpecSyncDecision(true);
            } else {
                persist(Message.system("[Reverse Sync] 用户拒绝更新 Spec，Spec 保持不变；请以 "
                        + specDisplayPath() + " 为准继续任务。"));
                listener.onSpecSyncDecision(false);
            }
        } else {
            Message user = Message.user(input);
            history.add(user);
            persist(user);
            phases.onUserInput(input).ifPresent(this::handlePhaseTransition);
            if (!PhaseStateMachine.isExecutionConfirmation(input))
                currentTask = input;
        }

        int toolCallsUsed = 0;
        while (true) {
            ChatResponse response;
            try {
                response = llmClient.chat(List.copyOf(history), tools.specs());
            } catch (ModelException e) {
                listener.onError("模型调用失败: " + e.getMessage());
                return;
            } catch (RuntimeException e) {
                listener.onError("模型调用异常: " + e.getMessage());
                return;
            }

            Message assistant = Message.assistant(response.content(), response.toolCalls());
            history.add(assistant);
            persist(assistant);

            if (!response.hasToolCalls()) {
                if (response.content() != null && !response.content().isBlank())
                    listener.onAssistantText(response.content());
                return;
            }
            if (response.content() != null && !response.content().isBlank())
                listener.onAssistantText(response.content());

            boolean limitReached = false;
            boolean paused = false;
            String pauseMessage = null;
            for (ToolCall call : response.toolCalls()) {
                if (paused) {
                    ToolResult skipped = ToolResult.error(pauseMessage);
                    history.add(Message.tool(call.id(), skipped.content()));
                    persistToolResult(call, skipped);
                    continue;
                }

                if (toolCallsUsed >= MAX_TOOL_CALLS_PER_TURN) {
                    String message = "Error: per-turn tool-call limit of "
                            + MAX_TOOL_CALLS_PER_TURN + " reached; this call was not executed.";
                    ToolResult limitResult = ToolResult.error(message);
                    history.add(Message.tool(call.id(), limitResult.content()));
                    persistToolResult(call, limitResult);
                    limitReached = true;
                    continue;
                }

                listener.onToolCall(call);
                ToolResult result;
                boolean executed = true;
                String rejection = checkToolAccess(call);
                if (rejection != null) {
                    result = ToolResult.error(rejection);
                    executed = false;
                } else {
                    try {
                        result = tools.execute(call);
                    } catch (RuntimeException e) {
                        result = ToolResult.error("Error: " + e.getMessage());
                    }
                }
                listener.onToolResult(call, result);
                history.add(Message.tool(call.id(), result.content()));
                persistToolResult(call, result);
                toolCallsUsed++;

                if (executed && isSpecMismatchResult(result)) {
                    SpecMismatch mismatch = toSpecMismatch(result);
                    pendingSpecMismatch = mismatch;
                    persist(Message.system("[Reverse Sync] 发现代码与 Spec 不一致：Spec 描述："
                            + mismatch.spec() + "；实际发现：" + mismatch.actual()
                            + "（" + mismatch.location() + "）；等待用户确认是否更新 Spec。"));
                    listener.onSpecMismatch(mismatch);
                    paused = true;
                    pauseMessage = "Error: 已暂停并等待用户确认是否更新 Spec；此工具调用未执行。";
                    continue;
                }

                if (executed && "run_test".equals(call.name())) {
                    boolean passed = testPassed(result);
                    phases.onTestResult(passed).ifPresent(this::handlePhaseTransition);
                    if (passed) {
                        consecutiveTestFailures = 0;
                        attemptedFixes.clear();
                    } else {
                        consecutiveTestFailures++;
                        if (consecutiveTestFailures >= MAX_CONSECUTIVE_TEST_FAILURES) {
                            RetryLimitReport report = buildRetryLimitReport(call, result);
                            listener.onRetryLimitReached(report);
                            persist(Message.system("[重试上限] run_test 连续失败 "
                                    + MAX_CONSECUTIVE_TEST_FAILURES
                                    + " 次，已暂停并等待用户指令。失败任务：" + report.task()
                                    + "；最后一次测试：" + report.testCommand()));
                            consecutiveTestFailures = 0;
                            attemptedFixes.clear();
                            paused = true;
                            pauseMessage = "Error: run_test 连续失败 " + MAX_CONSECUTIVE_TEST_FAILURES
                                    + " 次，已暂停并等待用户指令；此工具调用未执行。";
                        }
                    }
                } else if (executed && "write_file".equals(call.name()) && !result.error()) {
                    if (consecutiveTestFailures > 0)
                        attemptedFixes.add("write_file " + writePath(call));
                    if (specUpdatePending && isSpecFileWrite(call)) {
                        specUpdatePending = false;
                        persist(Message.system("[Reverse Sync] Spec 已更新：" + specDisplayPath()
                                + "；继续后续工作。"));
                        listener.onSpecUpdated(specDisplayPath());
                    }
                }

            }

            if (paused)
                return;
            if (limitReached) {
                listener.onToolLimitReached(MAX_TOOL_CALLS_PER_TURN);
                return;
            }
        }
    }

    public List<Message> history() {
        return Collections.unmodifiableList(history);
    }

    public AgentPhase phase() {
        return phases.current();
    }

    private void handlePhaseTransition(PhaseStateMachine.Transition transition) {
        listener.onPhaseChanged(transition.from(), transition.to());
        persist(Message.system("[阶段] " + transition.from().prefix() + " → "
                + transition.to().prefix() + "（" + transition.to().name() + "）"));
    }

    private static boolean testPassed(ToolResult result) {
        if (result.error())
            return false;
        return !Boolean.FALSE.equals(result.metadata().get("passed"));
    }

    private RetryLimitReport buildRetryLimitReport(ToolCall call, ToolResult result) {
        String command = result.metadata().get("command") instanceof String text
                && !text.isBlank()
                ? text
                : ToolCallText.summary(call);
        String tail = result.metadata().get("tail_30") instanceof String text
                ? text
                : lastLines(result.content(), RETRY_REPORT_TAIL_LINES);
        String task = currentTask == null || currentTask.isBlank() ? "(未命名任务)" : currentTask;
        return new RetryLimitReport(task, command, MAX_CONSECUTIVE_TEST_FAILURES,
                List.copyOf(attemptedFixes), tail);
    }

    private static String writePath(ToolCall call) {
        Object value = call.arguments().get("path");
        return value instanceof String text && !text.isBlank() ? text.trim() : "?";
    }

    static String lastLines(String text, int maxLines) {
        if (text == null || text.isBlank())
            return "";
        String[] lines = text.split("\\R");
        List<String> selected = new ArrayList<>();
        for (int i = lines.length - 1; i >= 0 && selected.size() < maxLines; i--) {
            String line = lines[i];
            if (line.isBlank())
                continue;
            selected.add(0, line);
        }
        return String.join("\n", selected);
    }

    private String checkToolAccess(ToolCall call) {
        String name = call.name();
        if (PhaseStateMachine.REPORT_SPEC_MISMATCH_TOOL.equals(name))
            return null;
        if (specUpdatePending) {
            if (isSpecFileWrite(call) || PhaseStateMachine.READ_ONLY_TOOLS.contains(name))
                return null;
            return "Error: Reverse Sync 已确认更新 Spec，必须先使用 write_file 更新 "
                    + specDisplayPath() + "，完成后再继续其他操作；" + name + " 暂不可用。";
        }
        if (!phases.allows(name))
            return phases.rejectionMessage(name);
        if ("write_file".equals(name) && isSpecFileWrite(call))
            return "Error: 修改 Spec 必须通过 Reverse Sync：先调用 report_spec_mismatch "
                    + "报告不一致并等待用户确认是否更新 Spec；不得自行决定更新 "
                    + specDisplayPath() + "。";
        return null;
    }

    private boolean isSpecFileWrite(ToolCall call) {
        if (specFile == null || !"write_file".equals(call.name()))
            return false;
        Object value = call.arguments().get("path");
        if (!(value instanceof String text) || text.isBlank())
            return false;
        try {
            Path candidate = Path.of(text);
            Path resolved = (candidate.isAbsolute() ? candidate : workingDirectory.resolve(candidate))
                    .normalize().toAbsolutePath();
            return resolved.equals(specFile);
        } catch (InvalidPathException e) {
            return false;
        }
    }
    private String specDisplayPath() {
        if (specFile == null)
            return "specs/current.md";
        try {
            if (specFile.startsWith(workingDirectory))
                return workingDirectory.relativize(specFile).toString().replace('\\', '/');
        } catch (IllegalArgumentException ignored) {}
        return specFile.toString().replace('\\', '/');
    }

    private static boolean isSpecMismatchResult(ToolResult result) {
        return Boolean.TRUE.equals(result.metadata().get("spec_mismatch"));
    }

    private static SpecMismatch toSpecMismatch(ToolResult result) {
        Map<String, Object> metadata = result.metadata();
        return new SpecMismatch(
                metadata.get("spec") instanceof String text ? text : "",
                metadata.get("actual") instanceof String text ? text : "",
                metadata.get("location") instanceof String text ? text : "");
    }

    private static SyncDecision parseSyncDecision(String input) {
        String normalized = input.strip().toLowerCase(Locale.ROOT);
        while (!normalized.isEmpty()
                && "。.!！?？~～，,".indexOf(normalized.charAt(normalized.length() - 1)) >= 0)
            normalized = normalized.substring(0, normalized.length() - 1).strip();
        if (SYNC_UPDATE_TOKENS.contains(normalized))
            return SyncDecision.UPDATE;
        if (SYNC_REJECT_TOKENS.contains(normalized))
            return SyncDecision.REJECT;
        return SyncDecision.UNKNOWN;
    }

    private static Path defaultWorkingDirectory() {
        return Path.of("").toAbsolutePath().normalize();
    }

    private enum SyncDecision {
        UPDATE,
        REJECT,
        UNKNOWN
    }

    private void persist(Message message) {
        try {
            sessionLogger.logMessage(message);
        } catch (RuntimeException e) {
            listener.onWarning("会话日志写入失败: " + e.getMessage());
        }
    }

    private void persistToolResult(ToolCall call, ToolResult result) {
        try {
            sessionLogger.logToolResult(call, result);
        } catch (RuntimeException e) {
            listener.onWarning("会话日志写入失败: " + e.getMessage());
        }
    }
}