package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReadFileToolTest {

    @TempDir
    Path tempDir;

    @Test
    void returnsContentWithLineNumbers() throws IOException {
        Files.writeString(tempDir.resolve("Sample.java"), "alpha\nbeta\ngamma\n");

        ToolResult result = new ReadFileTool(tempDir).execute(Map.of("path", "Sample.java"));

        assertFalse(result.error());
        assertTrue(result.content().contains("     1\talpha"));
        assertTrue(result.content().contains("     2\tbeta"));
        assertTrue(result.content().contains("     3\tgamma"));
    }

    @Test
    void honorsOffsetAndLimit() throws IOException {
        Path file = tempDir.resolve("Sample.java");
        Files.writeString(file, "one\ntwo\nthree\nfour\nfive\n");

        ToolResult result = new ReadFileTool(tempDir).execute(
                Map.of("path", "Sample.java", "offset", 2, "limit", 2));

        assertFalse(result.error());
        assertTrue(result.content().contains("     2\ttwo"));
        assertTrue(result.content().contains("     3\tthree"));
        assertFalse(result.content().contains("four"));
        assertTrue(result.content().contains("[truncated"));
        assertTrue(result.content().contains("offset=4"));
    }

    @Test
    void reportsOffsetBeyondEnd() throws IOException {
        Files.writeString(tempDir.resolve("Sample.java"), "one\ntwo\n");

        ToolResult result = new ReadFileTool(tempDir).execute(
                Map.of("path", "Sample.java", "offset", 10));

        assertFalse(result.error());
        assertTrue(result.content().contains("beyond the end"));
    }

    @Test
    void reportsMissingFile() {
        ToolException exception = assertThrows(ToolException.class,
                () -> new ReadFileTool(tempDir).execute(Map.of("path", "missing.txt")));

        assertTrue(exception.getMessage().contains("File not found"));
    }

    @Test
    void rejectsDirectoryAndBadArguments() {
        assertThrows(ToolException.class,
                () -> new ReadFileTool(tempDir).execute(Map.of("path", ".")));
        assertThrows(ToolException.class,
                () -> new ReadFileTool(tempDir).execute(Map.of()));
        assertThrows(ToolException.class,
                () -> new ReadFileTool(tempDir).execute(Map.of("path", "x", "limit", 0)));
    }
}