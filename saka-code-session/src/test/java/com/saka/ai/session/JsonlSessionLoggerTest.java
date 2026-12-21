package com.saka.ai.session;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saka.ai.types.Message;
import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonlSessionLoggerTest {

    @TempDir
    Path tempDir;

    @Test
    void writesReplayableJsonLines() throws IOException {
        Path sessionsDir = tempDir.resolve("sessions");
        JsonlSessionLogger logger = JsonlSessionLogger.open(sessionsDir);
        ToolCall call = new ToolCall("call_1", "read_file", Map.of("path", "pom.xml"));

        logger.logMessage(Message.system("system prompt"));
        logger.logMessage(Message.user("read the pom"));
        logger.logMessage(Message.assistant("Let me look.", List.of(call)));
        logger.logToolResult(call, ToolResult.ok("<project/>"));
        logger.logMessage(Message.assistant("The project is empty."));
        logger.close();

        assertTrue(Files.exists(logger.path()));
        List<String> rawLines = Files.readAllLines(logger.path());
        assertEquals(6, rawLines.size());

        ObjectMapper mapper = new ObjectMapper();
        JsonNode system = mapper.readTree(rawLines.get(0));
        assertEquals(1, system.path("seq").asInt());
        assertFalse(system.path("ts").asText().isBlank());
        assertEquals("system", system.path("role").asText());
        assertEquals("system prompt", system.path("content").asText());

        assertEquals("user", mapper.readTree(rawLines.get(1)).path("role").asText());

        JsonNode assistantText = mapper.readTree(rawLines.get(2));
        assertEquals("assistant", assistantText.path("role").asText());
        assertEquals("Let me look.", assistantText.path("content").asText());

        JsonNode toolCallLine = mapper.readTree(rawLines.get(3));
        assertEquals("assistant", toolCallLine.path("role").asText());
        assertEquals("call_1", toolCallLine.path("tool_call").path("id").asText());
        assertEquals("read_file", toolCallLine.path("tool_call").path("name").asText());
        assertEquals("pom.xml", toolCallLine.path("tool_call").path("args").path("path").asText());

        JsonNode toolResultLine = mapper.readTree(rawLines.get(4));
        assertEquals("tool", toolResultLine.path("role").asText());
        assertEquals("call_1", toolResultLine.path("tool_call_id").asText());
        assertEquals("read_file", toolResultLine.path("tool").asText());
        assertFalse(toolResultLine.path("is_error").asBoolean());
        assertEquals("<project/>", toolResultLine.path("tool_result").asText());

        assertEquals("assistant", mapper.readTree(rawLines.get(5)).path("role").asText());

        for (int i = 0; i < rawLines.size(); i++) {
            assertEquals(i + 1, mapper.readTree(rawLines.get(i)).path("seq").asInt());
        }
    }

    @Test
    void writesErrorResults() throws IOException {
        JsonlSessionLogger logger = JsonlSessionLogger.open(tempDir);
        ToolCall call = new ToolCall("call_1", "run_shell", Map.of("command", "rm -rf /"));

        logger.logToolResult(call, ToolResult.error("Error: rejected"));
        logger.close();

        JsonNode line = new ObjectMapper().readTree(Files.readString(logger.path()).trim());
        assertTrue(line.path("is_error").asBoolean());
        assertEquals("Error: rejected", line.path("tool_result").asText());
    }

    @Test
    void writesToolResultMetadataWhenPresent() throws IOException {
        JsonlSessionLogger logger = JsonlSessionLogger.open(tempDir);
        ToolCall call = new ToolCall("call_1", "run_test", Map.of("test_class", "HelloTest"));

        logger.logToolResult(call,
                ToolResult.ok("PASS", Map.of("passed", true, "duration_ms", 1234L)));
        logger.close();

        JsonNode line = new ObjectMapper().readTree(Files.readString(logger.path()).trim());
        assertTrue(line.path("metadata").path("passed").asBoolean());
        assertEquals(1234, line.path("metadata").path("duration_ms").asInt());
    }

    @Test
    void createsDistinctSessionFiles() {
        JsonlSessionLogger first = JsonlSessionLogger.open(tempDir);
        JsonlSessionLogger second = JsonlSessionLogger.open(tempDir);
        first.close();
        second.close();

        assertNotEquals(first.path(), second.path());
        assertTrue(Files.exists(first.path()));
        assertTrue(Files.exists(second.path()));
    }
}