package com.musiclabel.telegrambot.ai.exception;

/**
 * Exception thrown when the AI service is unavailable.
 * This allows callers to catch and handle AI failures gracefully
 * without accidentally sending error messages to users.
 */
public class AIServiceUnavailableException extends RuntimeException {

    public AIServiceUnavailableException(String message) {
        super(message);
    }

    public AIServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
