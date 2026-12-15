package com.saka.ai.types;

public final class ModelException extends SakaException {

    private final int statusCode;

    public ModelException(String message) {
        this(message, 0, null);
    }

    public ModelException(String message, Throwable cause) {
        this(message, 0, cause);
    }

    public ModelException(String message, int statusCode) {
        this(message, statusCode, null);
    }

    private ModelException(String message, int statusCode, Throwable cause) {
        super(message, cause);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }
}