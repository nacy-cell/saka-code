package com.saka.ai.model;

import com.saka.ai.types.ToolCall;

import java.util.List;


public record ChatResponse(String content, List<ToolCall> toolCalls) {

    public ChatResponse {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}