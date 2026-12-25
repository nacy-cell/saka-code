package com.saka.ai.agent;

import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;

public interface AgentListener {

    void onAssistantText(String text);

    void onToolCall(ToolCall call);

    default void onToolResult(ToolCall call, ToolResult result) {
    }

    default void onWarning(String message) {
    }

    default void onError(String message) {
    }

    default void onToolLimitReached(int limit) {
    }

    default void onPhaseChanged(AgentPhase from, AgentPhase to) {
    }

    default void onRetryLimitReached(RetryLimitReport report) {
    }

    default void onSpecMismatch(SpecMismatch mismatch) {
    }

    default void onSpecSyncDecision(boolean updateSpec) {
    }

    default void onSpecUpdated(String path) {
    }

    default void onReviewResult(ReviewResult result) {
    }
}