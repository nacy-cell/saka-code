package com.saka.ai.cli;

import org.jline.reader.LineReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class CliDependencyTest {

    @Test
    void jlineIsAvailable() {
        assertNotNull(LineReader.class);
    }

}