package com.saka.ai.session;

import com.saka.ai.types.Message;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionReplayerTest {

    @TempDir
    Path tempDir;

    @Test
    void replaysTranscript() throws Exception {
        JsonlSessionLogger logger = JsonlSessionLogger.open(tempDir);
        ToolCall call = new ToolCall("call_1", "read_file", Map.of("path", "pom.xml"));
        logger.logMessage(Message.system("system prompt"));
        logger.logMessage(Message.user("read the pom"));
        logger.logMessage(Message.assistant(null, List.of(call)));
        logger.logToolResult(call, ToolResult.ok("<project/>"));
        logger.logMessage(Message.assistant("It is an empty project."));
        logger.close();

        StringWriter output = new StringWriter();
        SessionReplayer.replay(logger.path(), new PrintWriter(output));

        String transcript = output.toString();
        assertTrue(transcript.contains("── session:"));
        assertTrue(transcript.contains("[system] system prompt"));
        assertTrue(transcript.contains("> read the pom"));
        assertTrue(transcript.contains("› Read(pom.xml)"));
        assertTrue(transcript.contains("← read_file: <project/>"));
        assertTrue(transcript.contains("⏺ It is an empty project."));
    }

    @Test
    void showsToolErrors() throws Exception {
        JsonlSessionLogger logger = JsonlSessionLogger.open(tempDir);
        ToolCall call = new ToolCall("call_1", "run_shell", Map.of("command", "mvn compile"));
        logger.logToolResult(call, ToolResult.error("Error: build failed"));
        logger.close();

        StringWriter output = new StringWriter();
        SessionReplayer.replay(logger.path(), new PrintWriter(output));

        assertTrue(output.toString().contains("✗ run_shell: Error: build failed"));
    }
}