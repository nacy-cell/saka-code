package com.saka.ai.tools;

import com.saka.ai.types.ToolCall;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import com.saka.ai.types.ToolSpec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolRegistryTest {

    private static final Tool OK_TOOL = new Tool() {
        @Override
        public String name() {
            return "ok_tool";
        }

        @Override
        public String description() {
            return "test tool";
        }

        @Override
        public Map<String, Object> parameters() {
            return Map.of("type", "object");
        }

        @Override
        public ToolResult execute(Map<String, Object> arguments) {
            return ToolResult.ok("ran with " + arguments.get("value"));
        }
    };

    @Test
    void exposesSpecs() {
        ToolRegistry registry = new ToolRegistry(List.of(OK_TOOL));

        List<ToolSpec> specs = registry.specs();

        assertEquals(1, specs.size());
        assertEquals("ok_tool", specs.get(0).name());
        assertEquals("test tool", specs.get(0).description());
    }

    @Test
    void executesKnownTool() {
        ToolRegistry registry = new ToolRegistry(List.of(OK_TOOL));

        ToolResult result = registry.execute(
                new ToolCall("call_1", "ok_tool", Map.of("value", 42)));

        assertFalse(result.error());
        assertEquals("ran with 42", result.content());
    }

    @Test
    void unknownToolBecomesErrorResult() {
        ToolRegistry registry = new ToolRegistry(List.of(OK_TOOL));

        ToolResult result = registry.execute(new ToolCall("call_1", "missing", Map.of()));

        assertTrue(result.error());
        assertTrue(result.content().contains("Unknown tool"));
    }

    @Test
    void toolExceptionBecomesErrorResult() {
        Tool failing = new Tool() {
            @Override
            public String name() {
                return "failing";
            }

            @Override
            public String description() {
                return "";
            }

            @Override
            public Map<String, Object> parameters() {
                return Map.of();
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments) {
                throw new ToolException("boom");
            }
        };
        ToolRegistry registry = new ToolRegistry(List.of(failing));

        ToolResult result = registry.execute(new ToolCall("call_1", "failing", Map.of()));

        assertTrue(result.error());
        assertEquals("Error: boom", result.content());
    }

    @Test
    void duplicateToolNamesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new ToolRegistry(List.of(OK_TOOL, OK_TOOL)));
    }
}