package com.saka.ai.session;

import com.saka.ai.types.FileDiff;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionDiffStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void derivesLogsDirectoryFromSessionLogPath() {
        Path sessionLog = tempDir.resolve(".agent/sessions/20261224-120000-000.jsonl");

        SessionDiffStore store = SessionDiffStore.forSession(sessionLog);

        assertEquals(tempDir.resolve(".agent/logs/20261224-120000-000/diffs").toAbsolutePath().normalize(),
                store.directory());
    }

    @Test
    void savesFullDiffWithUniqueNames() throws IOException {
        Path diffsDir = tempDir.resolve("logs/session-1/diffs");
        SessionDiffStore store = new SessionDiffStore(diffsDir);
        FileDiff diff = new FileDiff("src/main/java/Service.java",
                "--- a/src/main/java/Service.java\n+++ b/src/main/java/Service.java\n@@ -1,1 +1,1 @@\n-a\n+b\n",
                1, 1);

        Path first = store.save(diff);
        Path second = store.save(diff);

        assertTrue(Files.exists(first));
        assertTrue(Files.exists(second));
        assertNotEquals(first, second);
        assertEquals(diffsDir.toAbsolutePath().normalize(), first.getParent());
        assertTrue(first.getFileName().toString().endsWith("-src_main_java_Service.java.diff"));
        assertEquals(diff.unifiedDiff(), Files.readString(first));
    }

    @Test
    void sanitizesPathsForFileNames() {
        assertEquals("src_main_A.java", SessionDiffStore.sanitize("src/main/A.java"));
        assertEquals("diff", SessionDiffStore.sanitize("  "));
    }
}
