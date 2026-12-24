package com.saka.ai.types;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnifiedDiffTest {

    @Test
    void identicalContentProducesNoChanges() {
        FileDiff diff = UnifiedDiff.compute("A.java", "a\nb\n", "a\nb\n");

        assertEquals("A.java", diff.path());
        assertFalse(diff.hasChanges());
        assertEquals(0, diff.addedLines());
        assertEquals(0, diff.removedLines());
        assertEquals("", diff.unifiedDiff());
        assertEquals("+0 -0", diff.stats());
    }

    @Test
    void newFileAddsAllLines() {
        FileDiff diff = UnifiedDiff.compute("Service.java", "", "line1\nline2\n");

        assertTrue(diff.hasChanges());
        assertEquals(2, diff.addedLines());
        assertEquals(0, diff.removedLines());
        String text = diff.unifiedDiff();
        assertTrue(text.contains("--- a/Service.java"));
        assertTrue(text.contains("+++ b/Service.java"));
        assertTrue(text.contains("@@ -0,0 +1,2 @@"));
        assertTrue(text.contains("+line1"));
        assertTrue(text.contains("+line2"));
    }

    @Test
    void modifiedLineShowsRemovalAndAddition() {
        FileDiff diff = UnifiedDiff.compute("A.java",
                "class A {\n  int x = 1;\n}\n",
                "class A {\n  int x = 2;\n}\n");

        assertEquals(1, diff.addedLines());
        assertEquals(1, diff.removedLines());
        String text = diff.unifiedDiff();
        assertTrue(text.contains("@@ -1,3 +1,3 @@"));
        assertTrue(text.contains("-  int x = 1;"));
        assertTrue(text.contains("+  int x = 2;"));
        assertTrue(text.contains(" class A {"));
        assertTrue(text.contains(" }"));
    }

    @Test
    void distantChangesFormSeparateHunks() {
        StringBuilder oldText = new StringBuilder();
        StringBuilder newText = new StringBuilder();
        for (int i = 1; i <= 30; i++) {
            String oldLine = "line " + i;
            String newLine = i == 2 || i == 28 ? "changed " + i : oldLine;
            oldText.append(oldLine).append('\n');
            newText.append(newLine).append('\n');
        }

        FileDiff diff = UnifiedDiff.compute("Big.java", oldText.toString(), newText.toString());

        assertEquals(2, diff.addedLines());
        assertEquals(2, diff.removedLines());
        String text = diff.unifiedDiff();
        assertEquals(2, text.split("@@ ").length - 1);
        assertTrue(text.contains("-line 2"));
        assertTrue(text.contains("+changed 2"));
        assertTrue(text.contains("-line 28"));
        assertTrue(text.contains("+changed 28"));
        assertFalse(text.contains("line 15"));
    }

    @Test
    void nearbyChangesShareOneHunk() {
        String oldText = "a\nb\nc\nd\ne\nf\ng\n";
        String newText = "a\nb\nc\nD\ne\nf\ng\n";

        FileDiff diff = UnifiedDiff.compute("A.txt", oldText, newText);

        String text = diff.unifiedDiff();
        assertEquals(1, text.split("@@ ").length - 1);
        assertTrue(text.contains("-d"));
        assertTrue(text.contains("+D"));
    }

    @Test
    void handlesEmptyOldTextAndSingleTrailingNewline() {
        FileDiff diff = UnifiedDiff.compute("Empty.txt", "", "\n");

        assertEquals(1, diff.addedLines());
        assertEquals(0, diff.removedLines());
        assertTrue(diff.unifiedDiff().contains("+\n"));
    }
}
