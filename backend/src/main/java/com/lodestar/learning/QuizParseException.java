package com.lodestar.learning;

public class QuizParseException extends RuntimeException {

    public QuizParseException(String message) {
        super(message);
    }

    public QuizParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
