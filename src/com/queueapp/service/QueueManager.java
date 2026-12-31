package com.queueapp.service;

import com.queueapp.db.DatabaseManager;
import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.InvalidTokenException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.Customer;
import com.queueapp.model.DeskSpecialization;
import com.queueapp.model.ServiceType;
import com.queueapp.model.Token;
import com.queueapp.model.TokenStatus;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe implementation of IQueueManager using PriorityQueue,
 * Anti-Starvation Dynamic SLA Aging, and Smart Skill-Based Desk Routing.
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
            try {
                DatabaseManager.getInstance().saveToken(token);
            } catch (Exception ignored) {}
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
            try {
                DatabaseManager.getInstance().updateTokenServing(nextToken, counterId);
            } catch (Exception ignored) {}
            return nextToken;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Smart Skill-Based Dispatcher:
     * Attempts to find a matching waiting token for counter specialization,
     * while strictly honoring SLA Breached and VIP tokens first.
     */
    public Token serveNextForCounter(ServiceCounter counter) throws QueueEmptyException, CounterUnavailableException {
        if (counter == null) {
            throw new CounterUnavailableException("Counter object cannot be null.");
        }

        lock.lock();
        try {
            if (priorityQueue.isEmpty()) {
                throw new QueueEmptyException("No customers currently waiting in queue.");
            }

            List<Token> snapshot = new ArrayList<>(priorityQueue);
            Collections.sort(snapshot); // Sorted by effective priority

            Token selectedToken = null;

            // 1. If highest priority token is critically aged / SLA breached or VIP, serve it immediately
            Token topToken = snapshot.get(0);
            if (topToken.isSlaBreached() || topToken.getCustomer().getPriorityLevel().getRank() == 1) {
                selectedToken = topToken;
            } else {
                // 2. Otherwise, check if counter's specialization has an exact match in the waiting pool
                DeskSpecialization spec = counter.getSpecialization();
                for (Token t : snapshot) {
                    if (spec.getPrimaryService() == t.getServiceType()) {
                        selectedToken = t;
                        break;
                    }
                }
                // 3. Fallback: serve top effective priority token
                if (selectedToken == null) {
                    selectedToken = topToken;
                }
            }

            priorityQueue.remove(selectedToken);
            selectedToken.markServing(counter.getCounterId());
            try {
                DatabaseManager.getInstance().updateTokenServing(selectedToken, counter.getCounterId());
            } catch (Exception ignored) {}
            return selectedToken;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Aging Simulation Tick:
     * Advances simulated waiting time for all waiting tokens,
     * recalculating priority queue hierarchy dynamically.
     */
    public void applyAgingTick(int minutes) {
        lock.lock();
        try {
            List<Token> current = new ArrayList<>(priorityQueue);
            priorityQueue.clear();
            for (Token t : current) {
                t.addSimulatedWaitAging(minutes);
                priorityQueue.offer(t); // Re-inserts with updated effective score
            }
            try {
                DatabaseManager.getInstance().logEvent("AGING_TICK", null, null, "Applied aging tick: +" + minutes + " mins to " + current.size() + " tokens");
            } catch (Exception ignored) {}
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
            return 0;
        }

        if (targetToken.getStatus() == TokenStatus.COMPLETED || targetToken.getStatus() == TokenStatus.CANCELLED) {
            return 0;
        }

        lock.lock();
        try {
            List<Token> sortedWaiting = new ArrayList<>(priorityQueue);
            Collections.sort(sortedWaiting);

            int tokensAhead = 0;
            int totalMinutesAhead = 0;
            boolean found = false;

            for (Token t : sortedWaiting) {
                if (t.getFormattedTokenId().equalsIgnoreCase(normalizedId)) {
                    found = true;
                    break;
                }
                tokensAhead++;
                totalMinutesAhead += t.getEstimatedServiceMinutes();
            }

            if (!found) {
                return 0;
            }

            int effectiveCounters = Math.max(1, activeCounterCount);
            // Formula requested by user: (Total Tokens * Avg Wait Time) / Total Counters
            double avgWaitTime = (tokensAhead > 0) ? ((double) totalMinutesAhead / tokensAhead) : 5.0;
            return (int) Math.round((tokensAhead * avgWaitTime) / effectiveCounters);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Standard Queue EWT Formula: (Total Tokens * Avg Wait Time) / Total Counters
     */
    public int calculateGeneralQueueEwt(int totalTokens, double avgWaitTime, int totalCounters) {
        int counters = Math.max(1, totalCounters);
        return (int) Math.round((totalTokens * avgWaitTime) / counters);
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
            try {
                DatabaseManager.getInstance().updateTokenCancelled(targetToken);
            } catch (Exception ignored) {}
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

    public List<Token> getAllTokensSnapshot() {
        return new ArrayList<>(allTokensRegistry.values());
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

    public int getSlaBreachedCount() {
        lock.lock();
        try {
            int count = 0;
            for (Token t : priorityQueue) {
                if (t.isSlaBreached()) count++;
            }
            return count;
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
