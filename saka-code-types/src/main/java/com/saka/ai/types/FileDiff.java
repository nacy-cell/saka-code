package com.saka.ai.types;

import java.util.Objects;

public record FileDiff(String path, String unifiedDiff, int addedLines, int removedLines) {

    public FileDiff {
        path = Objects.requireNonNull(path, "path");
        unifiedDiff = Objects.requireNonNullElse(unifiedDiff, "");
        if (addedLines < 0 || removedLines < 0)
            throw new IllegalArgumentException(
                    "Line counts must not be negative: +" + addedLines + " -" + removedLines);
    }

    public boolean hasChanges() {
        return addedLines > 0 || removedLines > 0;
    }

    public String stats() {
        return "+" + addedLines + " -" + removedLines;
    }
}
