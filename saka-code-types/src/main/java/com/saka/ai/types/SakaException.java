package com.saka.ai.types;


public class SakaException extends RuntimeException {

    public SakaException(String message) {
        super(message);
    }

    public SakaException(String message, Throwable cause) {
        super(message, cause);
    }
}