package com.queueapp.exception;

/**
 * Thrown when an operation expects a waiting token but the queue is empty.
 */
public class QueueEmptyException extends QueueAppException {

    public QueueEmptyException() {
        super("The customer queue is currently empty. No tokens are waiting to be served.");
    }

    public QueueEmptyException(String message) {
        super(message);
    }
}
