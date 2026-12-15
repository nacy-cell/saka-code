package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunShellToolTest {

    @TempDir
    Path tempDir;

    @Test
    void acceptsWhitelistedCommands() {
        assertEquals(List.of("mvn", "compile", "-q"),
                RunShellTool.parseAllowedCommand("mvn compile -q"));
        assertEquals(List.of("mvn", "test", "-Dtest=HelloTest"),
                RunShellTool.parseAllowedCommand("mvn test -Dtest=HelloTest"));
        assertEquals(List.of("ls", "-la", "src"),
                RunShellTool.parseAllowedCommand("ls -la src"));
        assertEquals(List.of("cat", "pom.xml"),
                RunShellTool.parseAllowedCommand("cat pom.xml"));
    }

    @Test
    void rejectsCommandsOutsideTheWhitelist() {
        assertRejected("rm -rf /");
        assertRejected("mvn clean");
        assertRejected("mvn exec:java");
        assertRejected("bash -c id");
        assertRejected("mvn compile && echo pwned");
        assertRejected("mvn compile; rm -rf /");
        assertRejected("cat pom.xml > stolen.txt");
        assertRejected("cat \"pom.xml\"");
        assertRejected("ls $(whoami)");
        assertRejected("  ");
    }

    @Test
    void runsLsInWorkingDirectory() throws IOException {
        Files.writeString(tempDir.resolve("marker.txt"), "hello");

        ToolResult result = new RunShellTool(tempDir).execute(Map.of("command", "ls"));

        assertFalse(result.error());
        assertTrue(result.content().contains("marker.txt"));
        assertTrue(result.content().contains("exit code: 0"));
    }

    @Test
    void runsCatAndCapturesContent() throws IOException {
        Files.writeString(tempDir.resolve("marker.txt"), "hello world\n");

        ToolResult result = new RunShellTool(tempDir).execute(Map.of("command", "cat marker.txt"));

        assertFalse(result.error());
        assertTrue(result.content().contains("hello world"));
    }

    @Test
    void reportsNonZeroExitCodeAsError() {
        ToolResult result = new RunShellTool(tempDir).execute(Map.of("command", "cat missing.txt"));

        assertTrue(result.error());
        assertTrue(result.content().contains("exit code:"));
    }

    private static void assertRejected(String command) {
        assertThrows(ToolException.class, () -> RunShellTool.parseAllowedCommand(command),
                "expected command to be rejected: " + command);
    }
}