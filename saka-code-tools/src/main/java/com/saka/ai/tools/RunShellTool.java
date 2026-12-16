package com.saka.ai.tools;

import com.saka.ai.types.ToolException;
import com.saka.ai.types.ToolResult;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;


public final class RunShellTool implements Tool {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(120);

    private static final Set<String> PLAIN_COMMANDS = Set.of("ls", "cat");
    private static final Set<String> MVN_GOALS = Set.of("compile", "test");
    private static final String USAGE = "Allowed commands: \"ls [args]\", \"cat <file>\", "
            + "\"mvn compile [flags]\", \"mvn test [flags]\". Shell operators, quotes and "
            + "whitespace inside arguments are not supported.";
    private static final Pattern SAFE_TOKEN = Pattern.compile("[A-Za-z0-9_./\\\\:=@+,-]+");

    private final Path workingDirectory;
    private final Duration timeout;

    public RunShellTool(Path workingDirectory) {
        this(workingDirectory, DEFAULT_TIMEOUT);
    }

    public RunShellTool(Path workingDirectory, Duration timeout) {
        this.workingDirectory = Objects.requireNonNull(workingDirectory, "workingDirectory");
        this.timeout = timeout == null || timeout.isZero() || timeout.isNegative()
                ? DEFAULT_TIMEOUT
                : timeout;
    }

    @Override
    public String name() {
        return "run_shell";
    }

    @Override
    public String description() {
        return "Run a whitelisted shell command in the working directory. " + USAGE
                + " Returns the exit code and captured stdout/stderr.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "command", Map.of("type", "string",
                                "description", "Command to run. " + USAGE)
                ),
                "required", List.of("command")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String command = ToolArguments.requireString(arguments, "command");
        List<String> tokens = parseAllowedCommand(command);

        ProcessRunner.Result result = ProcessRunner.run(workingDirectory, tokens, timeout);

        StringBuilder output = new StringBuilder();
        output.append("$ ").append(command.trim()).append('\n');

        if (result.finished()) output.append("exit code: ").append(result.exitCode()).append('\n');
        else output.append("exit code: timeout\n");

        appendSection(output, "stdout", result.stdout());
        appendSection(output, "stderr", result.stderr());
        if (result.finished() && result.stdout().isEmpty() && result.stderr().isEmpty())
            output.append("(no output)\n");

        if (!result.finished()) {
            output.append("Command timed out after ").append(timeout.toSeconds())
                    .append("s and was terminated.\n");
            return ToolResult.error(output.toString());
        }

        return result.exitCode() == 0
                ? ToolResult.ok(output.toString())
                : ToolResult.error(output.toString());
    }


    static List<String> parseAllowedCommand(String command) {
        if (command == null || command.isBlank())
            throw new ToolException("Command must not be blank");
        String[] tokens = command.trim().split("\\s+");
        for (String token : tokens) {
            if (!SAFE_TOKEN.matcher(token).matches())
                throw new ToolException("Command rejected: unsafe token \"" + token + "\". " + USAGE);
        }

        String executable = tokens[0];
        if (PLAIN_COMMANDS.contains(executable))
            return List.copyOf(Arrays.asList(tokens));

        if ("mvn".equals(executable)) {
            if (tokens.length < 2 || !MVN_GOALS.contains(tokens[1]))
                throw new ToolException("Command rejected: only \"mvn compile\" and \"mvn test\" are allowed. " + USAGE);

            for (int i = 2; i < tokens.length; i++) {
                if (!tokens[i].startsWith("-"))
                    throw new ToolException("Command rejected: unexpected mvn argument \"" + tokens[i]
                            + "\". " + USAGE);
            }
            return List.copyOf(Arrays.asList(tokens));
        }
        throw new ToolException("Command rejected: \"" + executable + "\" is not allowed. " + USAGE);
    }

    private static void appendSection(StringBuilder output, String name, String text) {
        if (text.isEmpty())
            return;
        output.append("--- ").append(name).append(" ---\n").append(text);
        if (!text.endsWith("\n"))
            output.append('\n');
    }
}