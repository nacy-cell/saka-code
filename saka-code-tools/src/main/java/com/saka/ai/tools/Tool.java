package com.saka.ai.tools;

import com.saka.ai.types.ToolResult;

import java.util.Map;

public interface Tool {

    String name();

    String description();

    Map<String, Object> parameters();

    ToolResult execute(Map<String, Object> arguments);
}