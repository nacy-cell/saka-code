package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public final class RunTestTool implements Tool {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(10);
    public static final int MAX_OUTPUT_CHARS = 8000;
    public static final int TAIL_LINES = 20;

    static final String OUTPUT_HEADER = "--- output ---";
    private static final Pattern TEST_CLASS = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$.]*");
    private static final Pattern TESTS_RUN = Pattern.compile("Tests run:\\s*([\\d,]+)");
    private static final int MAX_TAIL_LINE_CHARS = 500;
    public static final int RETRY_REPORT_TAIL_LINES = 30;

    private final Path workingDirectory;
    private final Duration timeout;

    public RunTestTool(Path workingDirectory) {
        this(workingDirectory, DEFAULT_TIMEOUT);
    }

    public RunTestTool(Path workingDirectory, Duration timeout) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.timeout = timeout == null || timeout.isZero() || timeout.isNegative()
                ? DEFAULT_TIMEOUT
                : timeout;
    }

    @Override
    public String name() {
        return "run_test";
    }

    @Override
    public String description() {
        return "Run Maven tests with \"mvn test\". Optionally set test_class to run a single "
                + "test class (\"-Dtest=<class>\"), which also works in multi-module projects. "
                + "Returns PASS/FAIL, duration, exit code and "
                + "output truncated to " + MAX_OUTPUT_CHARS + " characters. "
                + "Prefer this over run_shell when verifying changes.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "test_class", Map.of("type", "string",
                                "description", "Optional Java test class, e.g. HelloTest "
                                        + "or com.example.HelloTest")
                ),
                "required", List.of()
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String testClass = ToolArguments.optionalString(arguments, "test_class");
        List<String> tokens = buildCommand(testClass);

        ProcessRunner.Result result = ProcessRunner.run(workingDirectory, tokens, timeout);
        String command = String.join(" ", tokens);
        String rawBody = renderBody(result);
        boolean passed = result.succeeded();
        if (passed && testClass != null && !testClass.isBlank() && !ranAnyTests(rawBody)) {
            passed = false;
            rawBody = rawBody + "\nNo tests matching \"" + testClass.trim()
                    + "\" were executed in any module.";
        }
        String tail = lastLines(rawBody, TAIL_LINES);

        StringBuilder content = new StringBuilder();
        content.append("$ ").append(command).append('\n');
        content.append("exit code: ")
                .append(result.finished() ? result.exitCode() : "timeout").append('\n');
        content.append("duration: ").append(formatDuration(result.duration())).append('\n');
        content.append(OUTPUT_HEADER).append('\n');
        content.append(truncate(rawBody, MAX_OUTPUT_CHARS)).append('\n');
        if (!result.finished())
            content.append("Tests timed out after ").append(timeout.toSeconds())
                    .append("s and were terminated.\n");

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("command", command);
        metadata.put("passed", passed);
        metadata.put("timed_out", !result.finished());
        metadata.put("duration_ms", result.duration().toMillis());
        metadata.put("duration_text", formatDuration(result.duration()));
        metadata.put("tail", tail);
        metadata.put("tail_30", lastLines(rawBody, RETRY_REPORT_TAIL_LINES));

        return passed
                ? ToolResult.ok(content.toString(), metadata)
                : ToolResult.error(content.toString(), metadata);
    }

    static List<String> buildCommand(String testClass) {
        if (testClass == null || testClass.isBlank())
            return List.of("mvn", "test");
        String normalized = testClass.trim();
        if (!TEST_CLASS.matcher(normalized).matches())
            throw new ToolException("Invalid test_class \"" + normalized
                    + "\": expected a Java class name such as HelloTest or com.example.HelloTest");
        return List.of("mvn", "test", "-Dtest=" + normalized,
                "-Dsurefire.failIfNoSpecifiedTests=false");
    }

    static boolean ranAnyTests(String output) {
        if (output == null || output.isEmpty())
            return false;
        Matcher matcher = TESTS_RUN.matcher(output);
        while (matcher.find()) {
            String count = matcher.group(1).replace(",", "");
            if (Integer.parseInt(count) > 0)
                return true;
        }
        return false;
    }

    static String truncate(String text, int maxChars) {
        if (text.length() <= maxChars)
            return text;
        int headChars = maxChars * 3 / 8;
        int tailChars = maxChars - headChars;
        int omitted = text.length() - headChars - tailChars;
        return text.substring(0, headChars)
                + "\n... [" + omitted + " characters omitted; output truncated to "
                + maxChars + " characters] ...\n"
                + text.substring(text.length() - tailChars);
    }

    static String lastLines(String text, int maxLines) {
        if (text == null || text.isBlank())
            return "";
        String[] lines = text.split("\\R");
        List<String> selected = new ArrayList<>();
        for (int i = lines.length - 1; i >= 0 && selected.size() < maxLines; i--) {
            String line = lines[i];
            if (line.isBlank())
                continue;
            if (line.length() > MAX_TAIL_LINE_CHARS)
                line = line.substring(0, MAX_TAIL_LINE_CHARS) + "…";
            selected.add(0, line);
        }
        return String.join("\n", selected);
    }

    static String formatDuration(Duration duration) {
        long millis = Math.max(0, duration.toMillis());
        return String.format(Locale.ROOT, "%.1fs", millis / 1000.0);
    }

    private static String renderBody(ProcessRunner.Result result) {
        StringBuilder body = new StringBuilder();
        appendSection(body, "stdout", result.stdout());
        appendSection(body, "stderr", result.stderr());
        String text = body.toString().stripTrailing();
        return text.isEmpty() ? "(no output)" : text;
    }

    private static void appendSection(StringBuilder output, String name, String text) {
        if (text.isEmpty())
            return;
        output.append("--- ").append(name).append(" ---\n").append(text);
        if (!text.endsWith("\n"))
            output.append('\n');
    }
}