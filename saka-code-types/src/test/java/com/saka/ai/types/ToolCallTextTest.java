package com.saka.ai.types;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ToolCallTextTest {

    @Test
    void summarisesVerificationTools() {
        assertEquals("Test(mvn test)",
                ToolCallText.summary(new ToolCall("1", "run_test", Map.of())));
        assertEquals("Test(mvn test -Dtest=HelloTest)",
                ToolCallText.summary(new ToolCall("2", "run_test",
                        Map.of("test_class", "HelloTest"))));
        assertEquals("Grep(TODO)",
                ToolCallText.summary(new ToolCall("3", "grep", Map.of("pattern", "TODO"))));
        assertEquals("Grep(TODO, src)",
                ToolCallText.summary(new ToolCall("4", "grep",
                        Map.of("pattern", "TODO", "path", "src"))));
        assertEquals("ListFiles(**/*.java)",
                ToolCallText.summary(new ToolCall("5", "list_files",
                        Map.of("pattern", "**/*.java"))));
        assertEquals("SpecMismatch(src/Foo.java:12)",
                ToolCallText.summary(new ToolCall("6", "report_spec_mismatch",
                        Map.of("spec", "s", "actual", "a", "location", "src/Foo.java:12"))));
    }

    @Test
    void summarisesEditingTools() {
        assertEquals("Edit(src/Service.java)",
                ToolCallText.summary(new ToolCall("1", "replace_text",
                        Map.of("path", "src/Service.java", "old_text", "a", "new_text", "b"))));
        assertEquals("Edit(2 edits)",
                ToolCallText.summary(new ToolCall("2", "edit_multiple",
                        Map.of("edits", java.util.List.of(Map.of(), Map.of())))));
        assertEquals("Edit(1 edit)",
                ToolCallText.summary(new ToolCall("3", "edit_multiple",
                        Map.of("edits", java.util.List.of(Map.of())))));
    }
}