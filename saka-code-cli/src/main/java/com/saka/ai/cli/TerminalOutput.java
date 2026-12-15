package com.saka.ai.cli;

import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

import java.io.IOException;
import java.io.PrintWriter;

public final class TerminalOutput implements AutoCloseable {

    private final Terminal terminal;
    private final PrintWriter writer;

    private TerminalOutput(Terminal terminal) {
        this.terminal = terminal;
        this.writer = terminal.writer();
    }

    public static TerminalOutput open() throws IOException {
        Terminal terminal = TerminalBuilder.builder()
                .system(true)
                .name("saka-code")
                .dumb(true)
                .build();
        return new TerminalOutput(terminal);
    }

    public PrintWriter writer() {
        return writer;
    }

    Terminal terminal() {
        return terminal;
    }

    @Override
    public void close() {
        try {
            terminal.close();
        } catch (IOException ignored) {
            // terminal already gone
        }
    }
}