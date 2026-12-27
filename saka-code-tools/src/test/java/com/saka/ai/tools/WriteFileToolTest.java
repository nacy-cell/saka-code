package com.saka.ai.tools;

import com.saka.ai.types.DiffSink;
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

class WriteFileToolTest {

    @TempDir
    Path tempDir;

    @Test
    void createsNestedFile() throws IOException {
        ToolResult result = new WriteFileTool(tempDir).execute(Map.of(
                "path", "src/main/java/HelloWorld.java",
                "content", "public class HelloWorld {}\n"));

        assertFalse(result.error());
        assertTrue(result.content().contains("Created"));
        Path file = tempDir.resolve("src/main/java/HelloWorld.java");
        assertEquals("public class HelloWorld {}\n", Files.readString(file));
    }

    @Test
    void overwritesExistingFile() throws IOException {
        Path file = tempDir.resolve("notes.txt");
        Files.writeString(file, "old");
        WriteFileTool tool = new WriteFileTool(tempDir);

        ToolResult result = tool.execute(Map.of("path", "notes.txt", "content", "new"));

        assertFalse(result.error());
        assertTrue(result.content().contains("Overwrote"));
        assertEquals("new", Files.readString(file));
    }

    @Test
    void acceptsEmptyContent() throws IOException {
        ToolResult result = new WriteFileTool(tempDir).execute(Map.of("path", "empty.txt", "content", ""));

        assertFalse(result.error());
        assertTrue(result.content().contains("0 lines"));
        assertTrue(Files.readString(tempDir.resolve("empty.txt")).isEmpty());
    }

    @Test
    void rejectsMissingContent() {
        assertThrows(ToolException.class,
                () -> new WriteFileTool(tempDir).execute(Map.of("path", "x.txt")));
    }

    @Test
    void asksForApprovalAndRecordsDiffMetadata() throws IOException {
        Path existing = tempDir.resolve("Service.java");
        Files.writeString(existing, "line1\nline2\n");
        List<FileDiff> previews = new ArrayList<>();
        List<FileDiff> saved = new ArrayList<>();
        DiffSink sink = diff -> {
            saved.add(diff);
            Path file = tempDir.resolve("diff.txt");
            try {
                Files.writeString(file, diff.unifiedDiff());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return file;
        };
        WriteFileTool tool = new WriteFileTool(tempDir, diff -> {
            previews.add(diff);
            return true;
        }, sink);

        ToolResult result = tool.execute(Map.of("path", "Service.java", "content", "line1\nline2\nline3\n"));

        assertFalse(result.error());
        assertEquals(1, previews.size());
        assertEquals("Service.java", previews.get(0).path());
        assertEquals(1, previews.get(0).addedLines());
        assertEquals(0, previews.get(0).removedLines());
        assertEquals(1, saved.size());
        assertEquals("line1\nline2\nline3\n", Files.readString(existing));
        List<?> changes = (List<?>) result.metadata().get("changes");
        Map<?, ?> change = (Map<?, ?>) changes.get(0);
        assertEquals("Service.java", change.get("path"));
        assertEquals(1, change.get("added"));
        assertEquals(0, change.get("removed"));
        assertEquals("applied", change.get("status"));
        assertTrue(String.valueOf(change.get("diff_path")).endsWith("diff.txt"));
    }

    @Test
    void rejectionDiscardsChangeAndMarksMetadata() throws IOException {
        Path existing = tempDir.resolve("Service.java");
        Files.writeString(existing, "old\n");
        AtomicInteger saves = new AtomicInteger();
        WriteFileTool tool = new WriteFileTool(tempDir, diff -> false, diff -> {
            saves.incrementAndGet();
            return tempDir.resolve("unused.diff");
        });

        ToolResult result = tool.execute(Map.of("path", "Service.java", "content", "new\n"));

        assertTrue(result.error());
        assertTrue(result.content().contains("rejected"));
        assertEquals("old\n", Files.readString(existing));
        assertEquals(0, saves.get());
        assertEquals(Boolean.TRUE, result.metadata().get("rejected"));
        Map<?, ?> change = (Map<?, ?>) ((List<?>) result.metadata().get("changes")).get(0);
        assertEquals("rejected", change.get("status"));
    }

    @Test
    void unchangedContentSkipsApprovalAndDiffSink() throws IOException {
        Path existing = tempDir.resolve("Same.java");
        Files.writeString(existing, "same\n");
        AtomicInteger approvals = new AtomicInteger();
        AtomicInteger saves = new AtomicInteger();
        WriteFileTool tool = new WriteFileTool(tempDir, diff -> {
            approvals.incrementAndGet();
            return true;
        }, diff -> {
            saves.incrementAndGet();
            return tempDir.resolve("unused.diff");
        });

        ToolResult result = tool.execute(Map.of("path", "Same.java", "content", "same\n"));

        assertFalse(result.error());
        assertEquals(0, approvals.get());
        assertEquals(0, saves.get());
        Map<?, ?> change = (Map<?, ?>) ((List<?>) result.metadata().get("changes")).get(0);
        assertEquals("applied", change.get("status"));
        assertEquals(0, change.get("added"));
    }
}