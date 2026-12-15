package com.saka.ai.session;

import com.saka.ai.types.Message;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;

import java.nio.file.Path;

public interface SessionLogger extends AutoCloseable {

    Path path();

    void logMessage(Message message);

    void logToolResult(ToolCall call, ToolResult result);

    @Override
    void close();
}