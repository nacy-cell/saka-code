package com.saka.ai.types;

import java.util.ArrayList;
import java.util.List;

public final class UnifiedDiff {

    public static final int CONTEXT_LINES = 3;
    private static final long MAX_LCS_CELLS = 4_000_000L;

    public static FileDiff compute(String path, String oldText, String newText) {
        List<Op> ops = diffOps(splitLines(oldText), splitLines(newText));
        int added = 0;
        int removed = 0;
        for (Op op : ops) {
            if (op.kind() == Kind.INSERT)
                added++;
            else if (op.kind() == Kind.DELETE)
                removed++;
        }
        if (added == 0 && removed == 0)
            return new FileDiff(path, "", 0, 0);
        return new FileDiff(path, render(path, ops), added, removed);
    }

    static List<String> splitLines(String text) {
        if (text == null || text.isEmpty())
            return List.of();
        List<String> lines = new ArrayList<>(List.of(text.split("\\R", -1)));
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty())
            lines.remove(lines.size() - 1);
        return lines;
    }

    private static List<Op> diffOps(List<String> oldLines, List<String> newLines) {
        int m = oldLines.size();
        int n = newLines.size();
        if ((long) m * (n + 1) > MAX_LCS_CELLS)
            return fallbackOps(oldLines, newLines);

        int[][] lcs = new int[m + 1][n + 1];
        for (int i = m - 1; i >= 0; i--) {
            for (int j = n - 1; j >= 0; j--) {
                if (oldLines.get(i).equals(newLines.get(j)))
                    lcs[i][j] = lcs[i + 1][j + 1] + 1;
                else lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }

        List<Op> ops = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < m && j < n) {
            if (oldLines.get(i).equals(newLines.get(j))) {
                ops.add(new Op(Kind.EQUAL, oldLines.get(i)));
                i++;
                j++;
            } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
                ops.add(new Op(Kind.DELETE, oldLines.get(i++)));
            } else {
                ops.add(new Op(Kind.INSERT, newLines.get(j++)));
            }
        }
        while (i < m)
            ops.add(new Op(Kind.DELETE, oldLines.get(i++)));
        while (j < n)
            ops.add(new Op(Kind.INSERT, newLines.get(j++)));
        return ops;
    }

    private static List<Op> fallbackOps(List<String> oldLines, List<String> newLines) {
        List<Op> ops = new ArrayList<>(oldLines.size() + newLines.size());
        for (String line : oldLines)
            ops.add(new Op(Kind.DELETE, line));
        for (String line : newLines)
            ops.add(new Op(Kind.INSERT, line));
        return ops;
    }

    private static String render(String path, List<Op> ops) {
        StringBuilder out = new StringBuilder();
        out.append("--- a/").append(path).append('\n');
        out.append("+++ b/").append(path).append('\n');

        int[] oldBefore = new int[ops.size() + 1];
        int[] newBefore = new int[ops.size() + 1];
        List<Integer> changes = new ArrayList<>();
        for (int i = 0; i < ops.size(); i++) {
            Op op = ops.get(i);
            oldBefore[i + 1] = oldBefore[i] + (op.kind() == Kind.INSERT ? 0 : 1);
            newBefore[i + 1] = newBefore[i] + (op.kind() == Kind.DELETE ? 0 : 1);
            if (op.kind() != Kind.EQUAL)
                changes.add(i);
        }

        int cursor = 0;
        while (cursor < changes.size()) {
            int firstChange = changes.get(cursor);
            int lastChange = firstChange;
            int next = cursor + 1;
            while (next < changes.size()
                    && changes.get(next) - lastChange - 1 <= 2 * CONTEXT_LINES) {
                lastChange = changes.get(next);
                next++;
            }

            int start = Math.max(0, firstChange - CONTEXT_LINES);
            int end = Math.min(ops.size(), lastChange + CONTEXT_LINES + 1);
            int oldCount = oldBefore[end] - oldBefore[start];
            int newCount = newBefore[end] - newBefore[start];
            int oldStart = oldCount == 0 ? oldBefore[start] : oldBefore[start] + 1;
            int newStart = newCount == 0 ? newBefore[start] : newBefore[start] + 1;

            out.append("@@ -").append(oldStart).append(',').append(oldCount)
                    .append(" +").append(newStart).append(',').append(newCount)
                    .append(" @@\n");
            for (int i = start; i < end; i++) {
                Op op = ops.get(i);
                out.append(switch (op.kind()) {
                    case EQUAL -> ' ';
                    case DELETE -> '-';
                    case INSERT -> '+';
                }).append(op.text()).append('\n');
            }
            cursor = next;
        }
        return out.toString();
    }

    private enum Kind {
        EQUAL,
        DELETE,
        INSERT
    }

    private record Op(Kind kind, String text) {
    }
}
