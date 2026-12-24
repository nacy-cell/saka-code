package com.saka.ai.types;

import java.nio.file.Path;

@FunctionalInterface
public interface DiffSink {

    DiffSink NONE = diff -> null;

    Path save(FileDiff diff);
}
