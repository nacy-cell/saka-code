package com.saka.ai.agent;

import java.util.List;
import java.util.Objects;

public record RetryLimitReport(String task,
                               String testCommand,
                               int failures,
                               List<String> attemptedFixes,
                               String tailOutput) {

    public RetryLimitReport {
        task = Objects.requireNonNullElse(task, "");
        testCommand = Objects.requireNonNullElse(testCommand, "");
        attemptedFixes = List.copyOf(attemptedFixes == null ? List.of() : attemptedFixes);
        tailOutput = Objects.requireNonNullElse(tailOutput, "");
    }
}