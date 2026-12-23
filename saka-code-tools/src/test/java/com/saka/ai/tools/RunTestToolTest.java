package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunTestToolTest {

    @Test
    void buildsFullSuiteCommandByDefault() {
        assertEquals(List.of("mvn", "test"), RunTestTool.buildCommand(null));
        assertEquals(List.of("mvn", "test"), RunTestTool.buildCommand("   "));
    }

    @Test
    void buildsSingleClassCommand() {
        assertEquals(List.of("mvn", "test", "-Dtest=HelloTest",
                        "-Dsurefire.failIfNoSpecifiedTests=false"),
                RunTestTool.buildCommand("HelloTest"));
        assertEquals(List.of("mvn", "test", "-Dtest=com.saka.HelloTest",
                        "-Dsurefire.failIfNoSpecifiedTests=false"),
                RunTestTool.buildCommand("com.saka.HelloTest"));
    }

    @Test
    void detectsWhetherAnyTestsRan() {
        assertTrue(RunTestTool.ranAnyTests("[INFO] Tests run: 9, Failures: 0, Errors: 0, Skipped: 0"));
        assertTrue(RunTestTool.ranAnyTests("[INFO] Tests run: 1,234, Failures: 0, Errors: 0, Skipped: 0"));
        assertTrue(RunTestTool.ranAnyTests(
                "[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0\n"
                        + "[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0"));
        assertFalse(RunTestTool.ranAnyTests("[INFO] No tests to run.\n[INFO] BUILD SUCCESS"));
        assertFalse(RunTestTool.ranAnyTests("[INFO] Tests run: 0, Failures: 0, Errors: 0, Skipped: 0"));
        assertFalse(RunTestTool.ranAnyTests(""));
        assertFalse(RunTestTool.ranAnyTests(null));
    }

    @Test
    void rejectsUnsafeTestClassNames() {
        assertThrows(ToolException.class, () -> RunTestTool.buildCommand("HelloTest; rm -rf /"));
        assertThrows(ToolException.class, () -> RunTestTool.buildCommand("HelloTest && echo pwned"));
        assertThrows(ToolException.class, () -> RunTestTool.buildCommand("-Dtest=Other"));
    }

    @Test
    void truncatesLongOutputKeepingHeadAndTail() {
        String head = "HEAD-MARKER-" + "a".repeat(5000);
        String tailMarker = "-TAIL-MARKER";
        String text = head + "b".repeat(20000) + tailMarker;

        String truncated = RunTestTool.truncate(text, RunTestTool.MAX_OUTPUT_CHARS);

        assertTrue(truncated.startsWith("HEAD-MARKER-"));
        assertTrue(truncated.endsWith(tailMarker));
        assertTrue(truncated.contains("characters omitted; output truncated to 8000 characters"));
    }

    @Test
    void leavesShortOutputUntouched() {
        assertEquals("BUILD SUCCESS", RunTestTool.truncate("BUILD SUCCESS", 8000));
    }

    @Test
    void keepsTheLastLinesInOrder() {
        StringBuilder output = new StringBuilder();
        for (int i = 1; i <= 30; i++)
            output.append("line ").append(i).append('\n');

        String tail = RunTestTool.lastLines(output.toString(), 3);

        assertEquals("""
                line 28
                line 29
                line 30""", tail);
    }

    @Test
    void keepsThirtyLinesForRetryReports() {
        StringBuilder output = new StringBuilder();
        for (int i = 1; i <= 35; i++)
            output.append("line ").append(i).append('\n');

        String tail = RunTestTool.lastLines(output.toString(), RunTestTool.RETRY_REPORT_TAIL_LINES);

        assertEquals(30, tail.lines().count());
        assertTrue(tail.startsWith("line 6\n"));
        assertTrue(tail.endsWith("line 35"));
    }

    @Test
    void formatsDurationInSeconds() {
        assertEquals("12.3s", RunTestTool.formatDuration(Duration.ofMillis(12345)));
        assertEquals("0.5s", RunTestTool.formatDuration(Duration.ofMillis(500)));
    }
}