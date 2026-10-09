package com.queueapp.exception;

/**
 * Thrown when an invalid, non-existent, or expired token identifier is queried.
 */
public class InvalidTokenException extends QueueAppException {

    public InvalidTokenException(String tokenId) {
        super("Invalid Token: No active record found for token identifier '" + tokenId + "'.");
    }

    public InvalidTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
