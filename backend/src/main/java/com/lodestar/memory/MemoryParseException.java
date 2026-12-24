package com.lodestar.memory;

public class MemoryParseException extends RuntimeException {
    public MemoryParseException(String message) {
        super(message);
    }

    public MemoryParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
