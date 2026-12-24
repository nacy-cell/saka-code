package com.saka.ai.types;

@FunctionalInterface
public interface ChangeApprover {

    ChangeApprover AUTO = diff -> true;

    boolean approve(FileDiff diff);
}
