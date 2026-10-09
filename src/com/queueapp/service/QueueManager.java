package com.queueapp.service;

import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.InvalidTokenException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.Customer;
import com.queueapp.model.ServiceType;
import com.queueapp.model.Token;
import com.queueapp.model.TokenStatus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe implementation of IQueueManager using PriorityQueue,
 * explicit ReentrantLock synchronization, and lookup registries.
 */
public class QueueManager implements IQueueManager {
    private final PriorityQueue<Token> priorityQueue;
    private final Map<String, Token> allTokensRegistry;
    private final ReentrantLock lock;
    private final TokenGeneratorService tokenGenerator;
    private int activeCounterCount;

    public QueueManager(int initialActiveCounters) {
        this.priorityQueue = new PriorityQueue<>();
        this.allTokensRegistry = new ConcurrentHashMap<>();
        this.lock = new ReentrantLock(true); // Fair lock
        this.tokenGenerator = TokenGeneratorService.getInstance();
        this.activeCounterCount = Math.max(1, initialActiveCounters);
    }

    public synchronized void setActiveCounterCount(int count) {
        this.activeCounterCount = Math.max(1, count);
    }

    public synchronized int getActiveCounterCount() {
        return activeCounterCount;
    }

    @Override
    public Token issueToken(Customer customer, ServiceType serviceType) {
        lock.lock();
        try {
            Token token = tokenGenerator.generateToken(customer, serviceType);
            priorityQueue.offer(token);
            allTokensRegistry.put(token.getFormattedTokenId().toUpperCase(), token);
            return token;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Token serveNext(int counterId) throws QueueEmptyException, CounterUnavailableException {
        if (counterId <= 0) {
            throw new CounterUnavailableException(counterId, "Counter ID must be a positive integer.");
        }

        lock.lock();
        try {
            if (priorityQueue.isEmpty()) {
                throw new QueueEmptyException("No customers currently waiting in queue.");
            }

            Token nextToken = priorityQueue.poll();
            nextToken.markServing(counterId);
            return nextToken;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int calculateEstimatedWaitTime(String tokenId) throws InvalidTokenException {
        if (tokenId == null || tokenId.trim().isEmpty()) {
            throw new InvalidTokenException("Token ID cannot be null or empty.");
        }

        String normalizedId = tokenId.trim().toUpperCase();
        Token targetToken = allTokensRegistry.get(normalizedId);

        if (targetToken == null) {
            throw new InvalidTokenException(normalizedId);
        }

        if (targetToken.getStatus() == TokenStatus.SERVING) {
            return 0; // Already being served
        }

        if (targetToken.getStatus() == TokenStatus.COMPLETED || targetToken.getStatus() == TokenStatus.CANCELLED) {
            return 0;
        }

        lock.lock();
        try {
            // Sort a snapshot to find position & sum of processing time ahead
            List<Token> sortedWaiting = new ArrayList<>(priorityQueue);
            Collections.sort(sortedWaiting);

            int totalMinutesAhead = 0;
            boolean found = false;

            for (Token t : sortedWaiting) {
                if (t.getFormattedTokenId().equalsIgnoreCase(normalizedId)) {
                    found = true;
                    break;
                }
                totalMinutesAhead += t.getEstimatedServiceMinutes();
            }

            if (!found) {
                return 0;
            }

            // Distribute load across active service counters
            int effectiveCounters = Math.max(1, activeCounterCount);
            return (int) Math.ceil((double) totalMinutesAhead / effectiveCounters);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Token cancelToken(String tokenId) throws InvalidTokenException {
        if (tokenId == null || tokenId.trim().isEmpty()) {
            throw new InvalidTokenException("Token ID cannot be null or empty.");
        }

        String normalizedId = tokenId.trim().toUpperCase();
        lock.lock();
        try {
            Token targetToken = allTokensRegistry.get(normalizedId);
            if (targetToken == null) {
                throw new InvalidTokenException(normalizedId);
            }

            if (targetToken.getStatus() != TokenStatus.WAITING) {
                throw new InvalidTokenException("Token " + normalizedId + " cannot be cancelled as it is " + targetToken.getStatus().getDescription());
            }

            priorityQueue.remove(targetToken);
            targetToken.markCancelled();
            return targetToken;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<Token> getWaitingTokensSnapshot() {
        lock.lock();
        try {
            List<Token> snapshot = new ArrayList<>(priorityQueue);
            Collections.sort(snapshot);
            return Collections.unmodifiableList(snapshot);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public int getWaitingCount() {
        lock.lock();
        try {
            return priorityQueue.size();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean hasWaitingTokens() {
        lock.lock();
        try {
            return !priorityQueue.isEmpty();
        } finally {
            lock.unlock();
        }
    }

    public Token findTokenById(String tokenId) {
        if (tokenId == null) return null;
        return allTokensRegistry.get(tokenId.trim().toUpperCase());
    }
}
