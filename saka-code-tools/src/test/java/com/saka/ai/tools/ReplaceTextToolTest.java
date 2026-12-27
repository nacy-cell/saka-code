package com.saka.ai.tools;

import com.saka.ai.types.FileDiff;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplaceTextToolTest {

    @TempDir
    Path tempDir;

    @Test
    void replacesUniqueMatchAndRecordsDiff() throws IOException {
        Path file = tempDir.resolve("Service.java");
        Files.writeString(file, "class Service {\n  String name = \"old\";\n}\n");
        List<FileDiff> previews = new ArrayList<>();
        ReplaceTextTool tool = new ReplaceTextTool(tempDir, diff -> {
            previews.add(diff);
            return true;
        }, diff -> tempDir.resolve("service.diff"));

        ToolResult result = tool.execute(Map.of(
                "path", "Service.java",
                "old_text", "\"old\"",
                "new_text", "\"new\""));

        assertFalse(result.error());
        assertEquals("class Service {\n  String name = \"new\";\n}\n", Files.readString(file));
        assertEquals(1, previews.size());
        assertEquals("Service.java", previews.get(0).path());
        assertEquals(1, previews.get(0).addedLines());
        assertEquals(1, previews.get(0).removedLines());
        Map<?, ?> change = (Map<?, ?>) ((List<?>) result.metadata().get("changes")).get(0);
        assertEquals("applied", change.get("status"));
        assertTrue(String.valueOf(change.get("diff_path")).endsWith("service.diff"));
    }

    @Test
    void failsWithZeroOccurrences() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "hello world\n");
        ReplaceTextTool tool = new ReplaceTextTool(tempDir);

        ToolException error = assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "path", "A.java", "old_text", "missing", "new_text", "x")));

        assertTrue(error.getMessage().contains("0 occurrences"));
        assertEquals("hello world\n", Files.readString(file));
    }

    @Test
    void failsWithOccurrenceCountWhenNotUnique() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "foo\nfoo\nfoo\n");
        ReplaceTextTool tool = new ReplaceTextTool(tempDir);

        ToolException error = assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "path", "A.java", "old_text", "foo", "new_text", "bar")));

        assertTrue(error.getMessage().contains("3 times"));
        assertEquals("foo\nfoo\nfoo\n", Files.readString(file));
    }

    @Test
    void rejectsEmptyOldText() {
        ReplaceTextTool tool = new ReplaceTextTool(tempDir);

        assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "path", "A.java", "old_text", "", "new_text", "x")));
    }

    @Test
    void failsWhenFileDoesNotExist() {
        ReplaceTextTool tool = new ReplaceTextTool(tempDir);

        assertThrows(ToolException.class, () -> tool.execute(Map.of(
                "path", "Missing.java", "old_text", "a", "new_text", "b")));
    }

    @Test
    void rejectionLeavesFileUnchanged() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "old\n");
        ReplaceTextTool tool = new ReplaceTextTool(tempDir, diff -> false, diff -> tempDir.resolve("x.diff"));

        ToolResult result = tool.execute(Map.of(
                "path", "A.java", "old_text", "old", "new_text", "new"));

        assertTrue(result.error());
        assertEquals("old\n", Files.readString(file));
        assertEquals(Boolean.TRUE, result.metadata().get("rejected"));
        Map<?, ?> change = (Map<?, ?>) ((List<?>) result.metadata().get("changes")).get(0);
        assertEquals("rejected", change.get("status"));
    }
}
