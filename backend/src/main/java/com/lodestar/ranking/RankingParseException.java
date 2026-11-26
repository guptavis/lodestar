package com.lodestar.ranking;

public class RankingParseException extends RuntimeException {

    public RankingParseException(String message) {
        super(message);
    }

    public RankingParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
