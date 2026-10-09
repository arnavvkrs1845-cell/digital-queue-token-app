package com.queueapp.exception;

/**
 * Thrown when an action is dispatched to a service counter that is offline, busy, or non-existent.
 */
public class CounterUnavailableException extends QueueAppException {

    public CounterUnavailableException(int counterId, String reason) {
        super(String.format("Service Counter #%d is unavailable: %s", counterId, reason));
    }

    public CounterUnavailableException(String message) {
        super(message);
    }
}
