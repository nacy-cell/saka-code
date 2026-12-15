package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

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
}