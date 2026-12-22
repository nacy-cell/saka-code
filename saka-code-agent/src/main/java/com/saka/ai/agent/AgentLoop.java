package com.saka.ai.agent;

import com.saka.ai.model.ChatResponse;
import com.saka.ai.model.LlmClient;
import com.saka.ai.session.SessionLogger;
import com.saka.ai.tools.ToolRegistry;
import com.saka.ai.types.Message;
import com.saka.ai.types.ModelException;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class AgentLoop {

    public static final int MAX_TOOL_CALLS_PER_TURN = 30;

    private final LlmClient llmClient;
    private final ToolRegistry tools;
    private final SessionLogger sessionLogger;
    private final AgentListener listener;
    private final List<Message> history = new ArrayList<>();
    private final PhaseStateMachine phases;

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
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.sessionLogger = Objects.requireNonNull(sessionLogger, "sessionLogger");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.phases = Objects.requireNonNull(phases, "phases");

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

        Message user = Message.user(input);
        history.add(user);
        persist(user);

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
            phases.onUserInput(input).ifPresent(this::handlePhaseTransition);

            if (!response.hasToolCalls()) {
                if (response.content() != null && !response.content().isBlank())
                    listener.onAssistantText(response.content());
                return;
            }
            if (response.content() != null && !response.content().isBlank())
                listener.onAssistantText(response.content());

            boolean limitReached = false;
            for (ToolCall call : response.toolCalls()) {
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
//                try {
//                    result = tools.execute(call);
//                } catch (RuntimeException e) {
//                    result = ToolResult.error("Error: " + e.getMessage());
//                }
                boolean executed = true;
                String rejection = phases.allows(call.name())
                        ? null
                        : phases.rejectionMessage(call.name());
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

                if (executed && "run_test".equals(call.name()))
                    phases.onTestResult(testPassed(result)).ifPresent(this::handlePhaseTransition);

            }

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