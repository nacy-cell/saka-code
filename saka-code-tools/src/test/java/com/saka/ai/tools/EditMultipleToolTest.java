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
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EditMultipleToolTest {

    @TempDir
    Path tempDir;

    @Test
    void appliesEditsAcrossFilesAndReturnsPerEditStatus() throws IOException {
        Path a = tempDir.resolve("A.java");
        Path b = tempDir.resolve("B.java");
        Files.writeString(a, "class A { int x = 1; }\n");
        Files.writeString(b, "class B { int y = 1; }\n");
        List<FileDiff> previews = new ArrayList<>();
        AtomicInteger saves = new AtomicInteger();
        EditMultipleTool tool = new EditMultipleTool(tempDir, diff -> {
            previews.add(diff);
            return true;
        }, diff -> {
            saves.incrementAndGet();
            return tempDir.resolve("diff-" + saves.get() + ".diff");
        });

        ToolResult result = tool.execute(Map.of("edits", List.of(
                Map.of("path", "A.java", "old_text", "x = 1", "new_text", "x = 2"),
                Map.of("path", "B.java", "old_text", "y = 1", "new_text", "y = 2"))));

        assertFalse(result.error());
        assertEquals("class A { int x = 2; }\n", Files.readString(a));
        assertEquals("class B { int y = 2; }\n", Files.readString(b));
        assertEquals(2, previews.size());
        assertEquals(2, saves.get());
        assertTrue(result.content().contains("2 applied"));

        List<?> edits = (List<?>) result.metadata().get("edits");
        assertEquals(2, edits.size());
        assertEquals("applied", ((Map<?, ?>) edits.get(0)).get("status"));
        assertEquals("applied", ((Map<?, ?>) edits.get(1)).get("status"));
        assertEquals(2, ((List<?>) result.metadata().get("changes")).size());
    }

    @Test
    void reportsPerEditErrorWhileApplyingValidEdits() throws IOException {
        Path a = tempDir.resolve("A.java");
        Path b = tempDir.resolve("B.java");
        Files.writeString(a, "one\n");
        Files.writeString(b, "two\n");
        EditMultipleTool tool = new EditMultipleTool(tempDir);

        ToolResult result = tool.execute(Map.of("edits", List.of(
                Map.of("path", "A.java", "old_text", "one", "new_text", "ONE"),
                Map.of("path", "B.java", "old_text", "missing", "new_text", "X"),
                Map.of("path", "B.java", "old_text", "two", "new_text", "TWO"))));

        assertTrue(result.error());
        assertEquals("ONE\n", Files.readString(a));
        assertEquals("TWO\n", Files.readString(b));
        assertTrue(result.content().contains("2 applied, 0 rejected, 1 failed"));
        assertTrue(result.content().contains("[2] error: B.java: old_text matched 0 times"));

        List<?> edits = (List<?>) result.metadata().get("edits");
        assertEquals("applied", ((Map<?, ?>) edits.get(0)).get("status"));
        assertEquals("error", ((Map<?, ?>) edits.get(1)).get("status"));
        assertTrue(String.valueOf(((Map<?, ?>) edits.get(1)).get("error")).contains("0 times"));
        assertEquals("applied", ((Map<?, ?>) edits.get(2)).get("status"));
    }

    @Test
    void rejectedFileIsNotWrittenWhileOtherFilesStillApply() throws IOException {
        Path a = tempDir.resolve("A.java");
        Path b = tempDir.resolve("B.java");
        Files.writeString(a, "a1\n");
        Files.writeString(b, "b1\n");
        EditMultipleTool tool = new EditMultipleTool(tempDir,
                diff -> !diff.path().endsWith("B.java"), diff -> tempDir.resolve("d.diff"));

        ToolResult result = tool.execute(Map.of("edits", List.of(
                Map.of("path", "A.java", "old_text", "a1", "new_text", "a2"),
                Map.of("path", "B.java", "old_text", "b1", "new_text", "b2"))));

        assertTrue(result.error());
        assertEquals("a2\n", Files.readString(a));
        assertEquals("b1\n", Files.readString(b));
        assertEquals(Boolean.TRUE, result.metadata().get("rejected"));
        List<?> edits = (List<?>) result.metadata().get("edits");
        assertEquals("applied", ((Map<?, ?>) edits.get(0)).get("status"));
        assertEquals("rejected", ((Map<?, ?>) edits.get(1)).get("status"));
    }

    @Test
    void appliesSequentialEditsToSameFileInOrder() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "alpha\n");
        AtomicInteger approvals = new AtomicInteger();
        EditMultipleTool tool = new EditMultipleTool(tempDir, diff -> {
            approvals.incrementAndGet();
            return true;
        }, diff -> tempDir.resolve("d.diff"));

        ToolResult result = tool.execute(Map.of("edits", List.of(
                Map.of("path", "A.java", "old_text", "alpha", "new_text", "beta"),
                Map.of("path", "A.java", "old_text", "beta", "new_text", "gamma"))));

        assertFalse(result.error());
        assertEquals("gamma\n", Files.readString(file));
        assertEquals(1, approvals.get());
        assertEquals(1, ((List<?>) result.metadata().get("changes")).size());
    }

    @Test
    void reportsAmbiguousMatchWithOccurrenceCount() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "x\nx\n");
        EditMultipleTool tool = new EditMultipleTool(tempDir);

        ToolResult result = tool.execute(Map.of("edits", List.of(
                Map.of("path", "A.java", "old_text", "x", "new_text", "y"))));

        assertTrue(result.error());
        assertTrue(result.content().contains("2 times"));
        assertEquals("x\nx\n", Files.readString(file));
    }

    @Test
    void rejectsEmptyOrMalformedEditsList() {
        EditMultipleTool tool = new EditMultipleTool(tempDir);

        assertThrows(ToolException.class, () -> tool.execute(Map.of()));
        assertThrows(ToolException.class, () -> tool.execute(Map.of("edits", List.of())));
        assertThrows(ToolException.class, () -> tool.execute(Map.of("edits", "not-a-list")));
    }

    @Test
    void malformedEditEntryBecomesPerEditError() throws IOException {
        Path file = tempDir.resolve("A.java");
        Files.writeString(file, "a\n");
        EditMultipleTool tool = new EditMultipleTool(tempDir);

        ToolResult result = tool.execute(Map.of("edits", List.of(
                "not-an-object",
                Map.of("path", "A.java", "old_text", "a"))));

        assertTrue(result.error());
        assertEquals("a\n", Files.readString(file));
        assertEquals(2, ((List<?>) result.metadata().get("edits")).size());
    }
}
