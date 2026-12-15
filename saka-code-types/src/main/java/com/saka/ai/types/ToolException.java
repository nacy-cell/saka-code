package com.saka.ai.types;

public final class ToolException extends SakaException {

    public ToolException(String message) {
        super(message);
    }

    public ToolException(String message, Throwable cause) {
        super(message, cause);
    }
}