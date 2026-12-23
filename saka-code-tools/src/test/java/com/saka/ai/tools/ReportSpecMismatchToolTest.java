package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportSpecMismatchToolTest {

    private final ReportSpecMismatchTool tool = new ReportSpecMismatchTool();

    @Test
    void reportsMismatchWithStructuredMetadata() {
        ToolResult result = tool.execute(Map.of(
                "spec", "GET /health 返回 ok",
                "actual", "返回 404",
                "location", "src/main/java/HealthController.java:12"));

        assertFalse(result.error());
        assertEquals(Boolean.TRUE, result.metadata().get("spec_mismatch"));
        assertEquals("GET /health 返回 ok", result.metadata().get("spec"));
        assertEquals("返回 404", result.metadata().get("actual"));
        assertEquals("src/main/java/HealthController.java:12", result.metadata().get("location"));
        assertTrue(result.content().contains("specs/current.md"));
    }

    @Test
    void acceptsLineRangesAndWindowsPaths() {
        ToolResult result = tool.execute(Map.of(
                "spec", "s",
                "actual", "a",
                "location", "src/Foo.java:10-12"));

        assertFalse(result.error());
        assertEquals("src/Foo.java:10-12", result.metadata().get("location"));
    }

    @Test
    void rejectsLocationWithoutLineNumber() {
        assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "spec", "s",
                "actual", "a",
                "location", "src/Foo.java")));
    }

    @Test
    void rejectsMissingArguments() {
        assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "spec", "s",
                "location", "src/Foo.java:1")));
        assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "spec", " ",
                "actual", "a",
                "location", "src/Foo.java:1")));
    }
}