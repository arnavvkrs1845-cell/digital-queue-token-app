package com.queueapp.exception;

/**
 * Base custom checked exception for all domain-specific errors in the Queue Application.
 */
public class QueueAppException extends Exception {

    public QueueAppException(String message) {
        super(message);
    }

    public QueueAppException(String message, Throwable cause) {
        super(message, cause);
    }
}
