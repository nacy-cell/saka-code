package com.saka.ai.tools;

import com.saka.ai.types.ChangeApprover;
import com.saka.ai.types.DiffSink;
import com.saka.ai.types.FileDiff;
import com.saka.ai.types.ToolException;
import com.saka.ai.types.UnifiedDiff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class EditSupport {

    static String displayPath(Path workingDirectory, Path path) {
        return ToolFiles.displayPath(workingDirectory, path);
    }

    static String readFile(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ToolException("Failed to read " + path + ": " + e.getMessage(), e);
        }
    }

    static void writeFile(Path path, String content) {
        try {
            Path parent = path.getParent();
            if (parent != null)
                Files.createDirectories(parent);
            Files.writeString(path, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ToolException("Failed to write " + path + ": " + e.getMessage(), e);
        }
    }

    static int countOccurrences(String text, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int index = text.indexOf(needle, from);
            if (index < 0)
                return count;
            count++;
            from = index + needle.length();
        }
    }

    static String replaceOnce(String text, String oldText, String newText) {
        int index = text.indexOf(oldText);
        return text.substring(0, index) + newText + text.substring(index + oldText.length());
    }

    static boolean askApproval(FileDiff diff, ChangeApprover approver) {
        if (!diff.hasChanges())
            return true;
        return approver.approve(diff);
    }

    static Path saveDiff(FileDiff diff, DiffSink sink) {
        if (!diff.hasChanges() || sink == null)
            return null;
        return sink.save(diff);
    }

    static FileDiff diff(Path workingDirectory, Path path, String oldContent, String newContent) {
        return UnifiedDiff.compute(displayPath(workingDirectory, path), oldContent, newContent);
    }

    static Map<String, Object> change(Path workingDirectory, Path path, FileDiff diff,
                                      String status, Path diffPath) {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("path", displayPath(workingDirectory, path));
        change.put("added", diff.addedLines());
        change.put("removed", diff.removedLines());
        change.put("status", status);
        if (diffPath != null)
            change.put("diff_path", diffPath.toAbsolutePath().normalize().toString().replace('\\', '/'));
        return change;
    }

    static Map<String, Object> metadata(List<Map<String, Object>> changes, boolean rejected) {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("changes", List.copyOf(changes));
        if (rejected)
            metadata.put("rejected", true);
        return metadata;
    }
}
