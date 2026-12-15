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
    private static final int HEAD_CHARS = 3000;
    private static final int TAIL_CHARS = 5000;
    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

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

        if (!Files.isDirectory(workingDirectory))
            throw new ToolException("Working directory does not exist: " + workingDirectory);

        List<String> processCommand = WINDOWS
                ? List.of("cmd.exe", "/c", command.trim())
                : tokens;

        Process process;
        try {
            process = new ProcessBuilder(processCommand)
                    .directory(workingDirectory.toFile())
                    .redirectErrorStream(false)
                    .start();
        } catch (IOException e) {
            throw new ToolException("Failed to start command: " + e.getMessage(), e);
        }

        AtomicReference<CapturedOutput> stdoutRef = new AtomicReference<>(CapturedOutput.empty());
        AtomicReference<CapturedOutput> stderrRef = new AtomicReference<>(CapturedOutput.empty());
        Thread stdoutThread = Thread.ofVirtual().name("run-shell-stdout")
                .start(() -> stdoutRef.set(readStream(process.getInputStream())));
        Thread stderrThread = Thread.ofVirtual().name("run-shell-stderr")
                .start(() -> stderrRef.set(readStream(process.getErrorStream())));

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new ToolException("Interrupted while running command", e);
        }

        if (!finished) {
            process.destroyForcibly();
            try {
                process.waitFor(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        join(stdoutThread);
        join(stderrThread);

        CapturedOutput stdout = stdoutRef.get();
        CapturedOutput stderr = stderrRef.get();

        StringBuilder output = new StringBuilder();
        output.append("$ ").append(command.trim()).append('\n');

        if (finished) output.append("exit code: ").append(process.exitValue()).append('\n');
        else output.append("exit code: timeout\n");

        appendSection(output, "stdout", stdout.text());
        appendSection(output, "stderr", stderr.text());
        if (finished && stdout.text().isEmpty() && stderr.text().isEmpty())
            output.append("(no output)\n");

        if (!finished) {
            output.append("Command timed out after ").append(timeout.toSeconds())
                    .append("s and was terminated.\n");
            return ToolResult.error(output.toString());
        }

        return process.exitValue() == 0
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

    private static void join(Thread thread) {
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }


    private static CapturedOutput readStream(InputStream stream) {
        StringBuilder head = new StringBuilder();
        StringBuilder tail = new StringBuilder();
        long total = 0;
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                total += read;
                String chunk = new String(buffer, 0, read);
                if (head.length() < HEAD_CHARS) {
                    int take = Math.min(HEAD_CHARS - head.length(), chunk.length());
                    head.append(chunk, 0, take);
                    chunk = chunk.substring(take);
                }
                if (!chunk.isEmpty()) {
                    tail.append(chunk);
                    if (tail.length() > TAIL_CHARS)
                        tail.delete(0, tail.length() - TAIL_CHARS);
                }
            }
        } catch (IOException e) {
            return new CapturedOutput("[failed to read output: " + e.getMessage() + "]");
        }

        boolean truncated = total > (long) head.length() + tail.length();
        if (!truncated) {
            if (tail.isEmpty())
                return new CapturedOutput(head.toString());
            return new CapturedOutput(head + tail.toString());
        }
        long omitted = total - head.length() - tail.length();
        return new CapturedOutput(head + "\n...[" + omitted + " characters omitted]...\n" + tail);
    }

    private record CapturedOutput(String text) {
        static CapturedOutput empty() {
            return new CapturedOutput("");
        }
    }
}