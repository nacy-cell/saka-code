package com.saka.ai.agent;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class PhaseStateMachine {

    public static final Set<String> READ_ONLY_TOOLS = Set.of("read_file", "grep", "list_files");
    public static final String REPORT_SPEC_MISMATCH_TOOL = "report_spec_mismatch";

    private static final Set<String> EXECUTION_CONFIRMATIONS = Set.of(
            "执行", "开始执行", "确认执行", "执行计划", "按计划执行",
            "确认", "确认计划", "同意", "开始", "y", "yes", "ok");

    private AgentPhase current;

    public PhaseStateMachine() {
        this(AgentPhase.PLANNING);
    }

    public PhaseStateMachine(AgentPhase initial) {
        this.current = Objects.requireNonNull(initial, "initial");
    }

    public AgentPhase current() {
        return current;
    }

    public static boolean isExecutionConfirmation(String input) {
        if (input == null)
            return false;
        String normalized = input.strip().toLowerCase(Locale.ROOT);
        while (!normalized.isEmpty() && isTrailingPunctuation(normalized.charAt(normalized.length() - 1)))
            normalized = normalized.substring(0, normalized.length() - 1).strip();
        return EXECUTION_CONFIRMATIONS.contains(normalized);
    }

    public Optional<Transition> onUserInput(String input) {
        if (current != AgentPhase.EXECUTING && isExecutionConfirmation(input))
            return transitionTo(AgentPhase.EXECUTING);
        return Optional.empty();
    }

    public Optional<Transition> onTestResult(boolean passed) {
        if (passed) {
            if (current == AgentPhase.EXECUTING)
                return transitionTo(AgentPhase.VERIFYING);
            return Optional.empty();
        }
        if (current == AgentPhase.VERIFYING)
            return transitionTo(AgentPhase.EXECUTING);
        return Optional.empty();
    }

    public Optional<Transition> transitionTo(AgentPhase target) {
        Objects.requireNonNull(target, "target");
        if (current == target)
            return Optional.empty();
        AgentPhase from = current;
        current = target;
        return Optional.of(new Transition(from, target));
    }

    public boolean allows(String toolName) {
        return allows(current, toolName);
    }

    public static boolean allows(AgentPhase phase, String toolName) {
        Objects.requireNonNull(phase, "phase");
        if (REPORT_SPEC_MISMATCH_TOOL.equals(toolName))
            return true;
        return switch (phase) {
            case PLANNING -> READ_ONLY_TOOLS.contains(toolName);
            case EXECUTING -> true;
            case VERIFYING -> READ_ONLY_TOOLS.contains(toolName) || "run_test".equals(toolName);
        };
    }

    public String rejectionMessage(String toolName) {
        return switch (current) {
            case PLANNING -> "Error: 当前阶段 [规划] 仅允许只读工具（read_file、grep、list_files）与 "
                    + REPORT_SPEC_MISMATCH_TOOL + "，" + toolName
                    + " 不可用。请先向用户呈现计划，等待用户输入“执行”后再修改。";
            case VERIFYING -> "Error: 当前阶段 [验证] 仅允许 run_test、只读工具（read_file、grep、list_files）与 "
                    + REPORT_SPEC_MISMATCH_TOOL + "，" + toolName
                    + " 不可用。如需修改代码，请等待用户输入“执行”返回 [执行] 阶段。";
            case EXECUTING -> "";
        };
    }

    private static boolean isTrailingPunctuation(char c) {
        return c == '。' || c == '.' || c == '!' || c == '！' || c == '?' || c == '？'
                || c == '~' || c == '～' || c == '，' || c == ',';
    }

    public record Transition(AgentPhase from, AgentPhase to) {
    }
}