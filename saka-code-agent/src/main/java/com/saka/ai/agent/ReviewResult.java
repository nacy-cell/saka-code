package com.saka.ai.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public record ReviewResult(boolean compliant, List<ReviewViolation> violations, String rawOutput) {

    public ReviewResult {
        violations = List.copyOf(violations == null ? List.of() : violations);
        rawOutput = Objects.requireNonNullElse(rawOutput, "");
    }

    public static ReviewResult parse(String output) {
        String raw = Objects.requireNonNullElse(output, "");
        List<ReviewViolation> violations = new ArrayList<>();
        for (String line : raw.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty())
                continue;
            if (trimmed.contains("✗") || trimmed.contains("越界"))
                violations.add(parseViolation(trimmed));
        }
        if (!violations.isEmpty())
            return new ReviewResult(false, violations, raw);
        if (raw.contains("✓") && raw.contains("合规"))
            return new ReviewResult(true, List.of(), raw);

        String summary = raw.strip();
        if (summary.isEmpty())
            summary = "(审查子 Agent 无输出)";
        return new ReviewResult(false,
                List.of(new ReviewViolation("?", "无法解析审查输出: " + firstLine(summary))),
                raw);
    }

    public String summaryLine() {
        if (compliant)
            return "✓ 合规";
        return violations.stream()
                .map(ReviewViolation::display)
                .collect(Collectors.joining("\n"));
    }

    public String inlineSummary() {
        return summaryLine().replace("\n", "；");
    }

    private static ReviewViolation parseViolation(String line) {
        String text = line.strip();
        while (text.startsWith("-") || text.startsWith("*"))
            text = text.substring(1).strip();
        int cross = text.indexOf('✗');
        if (cross >= 0)
            text = text.substring(cross + 1).strip();
        if (text.startsWith("越界"))
            text = text.substring("越界".length()).strip();
        while (!text.isEmpty() && (text.charAt(0) == ':' || text.charAt(0) == '：'))
            text = text.substring(1).strip();

        int separator = findSeparator(text);
        if (separator < 0)
            return new ReviewViolation(text, "");
        int length = text.charAt(separator) == '—' || text.charAt(separator) == '–' ? 1 : 3;
        String location = text.substring(0, separator).strip();
        String reason = text.substring(Math.min(text.length(), separator + length)).strip();
        return new ReviewViolation(location, reason);
    }

    private static int findSeparator(String text) {
        int best = -1;
        for (String candidate : new String[]{"—", "–", " -- ", " - "}) {
            int index = text.indexOf(candidate);
            if (index >= 0 && (best < 0 || index < best))
                best = index;
        }
        return best;
    }

    private static String firstLine(String text) {
        int newline = text.indexOf('\n');
        return newline < 0 ? text : text.substring(0, newline).strip();
    }
}
