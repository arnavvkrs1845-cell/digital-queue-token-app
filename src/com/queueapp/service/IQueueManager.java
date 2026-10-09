package com.queueapp.service;

import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.InvalidTokenException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.Customer;
import com.queueapp.model.ServiceType;
import com.queueapp.model.Token;

import java.util.List;

/**
 * Contract defining all Queue Management operations (Abstraction).
 */
public interface IQueueManager {

    /**
     * Issues a new token for the given customer and service type.
     */
    Token issueToken(Customer customer, ServiceType serviceType);

    /**
     * Retrieves and removes the highest-priority token from the queue for a specific counter.
     */
    Token serveNext(int counterId) throws QueueEmptyException, CounterUnavailableException;

    /**
     * Calculates the dynamic Estimated Waiting Time (EWT) in minutes for a given token ID.
     */
    int calculateEstimatedWaitTime(String tokenId) throws InvalidTokenException;

    /**
     * Cancels an existing waiting token.
     */
    Token cancelToken(String tokenId) throws InvalidTokenException;

    /**
     * Returns a snapshot list of currently waiting tokens in priority order.
     */
    List<Token> getWaitingTokensSnapshot();

    /**
     * Gets total number of waiting customers.
     */
    int getWaitingCount();

    /**
     * Checks if there are tokens waiting in the queue.
     */
    boolean hasWaitingTokens();
}
