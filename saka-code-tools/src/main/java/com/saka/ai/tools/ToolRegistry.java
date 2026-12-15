package com.saka.ai.tools;

import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import com.saka.ai.types.ToolSpec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;


public final class ToolRegistry {

    private final Map<String, Tool> tools;

    public ToolRegistry(List<Tool> tools) {
        Objects.requireNonNull(tools, "tools");
        Map<String, Tool> byName = new LinkedHashMap<>();
        for (Tool tool : tools) {
            Tool previous = byName.putIfAbsent(tool.name(), tool);
            if (previous != null)
                throw new IllegalArgumentException("Duplicate tool name: " + tool.name());
        }
        this.tools = Collections.unmodifiableMap(byName);
    }

    public List<ToolSpec> specs() {
        return tools.values().stream()
                .map(tool -> new ToolSpec(tool.name(), tool.description(), tool.parameters()))
                .toList();
    }

    public ToolResult execute(ToolCall call) {
        Tool tool = tools.get(call.name());
        if (tool == null)
            return ToolResult.error("Unknown tool \"" + call.name() + "\". Available tools: "
                    + String.join(", ", tools.keySet()));

        try {
            return tool.execute(call.arguments());
        } catch (ToolException e) {
            return ToolResult.error("Error: " + e.getMessage());
        } catch (RuntimeException e) {
            return ToolResult.error("Error: unexpected " + e.getClass().getSimpleName()
                    + ": " + e.getMessage());
        }
    }
}