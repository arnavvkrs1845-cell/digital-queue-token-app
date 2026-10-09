package com.queueapp.service;

import com.queueapp.model.Customer;
import com.queueapp.model.ServiceType;
import com.queueapp.model.Token;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe singleton service for generating unique sequential tokens.
 */
public class TokenGeneratorService {
    private static final TokenGeneratorService INSTANCE = new TokenGeneratorService();
    private final AtomicInteger sequenceCounter = new AtomicInteger(100);

    private TokenGeneratorService() {
        // Private constructor for Singleton
    }

    public static TokenGeneratorService getInstance() {
        return INSTANCE;
    }

    /**
     * Generates a new Token with an atomically incremented sequence number.
     */
    public Token generateToken(Customer customer, ServiceType serviceType) {
        int seqNumber = sequenceCounter.incrementAndGet();
        return new Token(seqNumber, customer, serviceType);
    }

    public int getCurrentSequenceNumber() {
        return sequenceCounter.get();
    }
}
