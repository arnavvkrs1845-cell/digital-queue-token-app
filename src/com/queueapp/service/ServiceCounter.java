package com.queueapp.service;

import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.Token;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Represents a physical or virtual Service Desk / Counter.
 * Implements Runnable for multi-threaded autonomous customer servicing.
 */
public class ServiceCounter implements Runnable {
    private final int counterId;
    private final String counterName;
    private final QueueManager queueManager;
    private final AtomicBoolean isRunning;
    private final AtomicBoolean isBusy;
    private final AtomicInteger servedCount;
    private final int speedMultiplier; // For simulation scaling

    private volatile Token currentServingToken;

    public ServiceCounter(int counterId, String counterName, QueueManager queueManager, int speedMultiplier) {
        this.counterId = counterId;
        this.counterName = counterName;
        this.queueManager = queueManager;
        this.speedMultiplier = Math.max(1, speedMultiplier);
        this.isRunning = new AtomicBoolean(false);
        this.isBusy = new AtomicBoolean(false);
        this.servedCount = new AtomicInteger(0);
    }

    public int getCounterId() {
        return counterId;
    }

    public String getCounterName() {
        return counterName;
    }

    public boolean isBusy() {
        return isBusy.get();
    }

    public boolean isRunning() {
        return isRunning.get();
    }

    public int getServedCount() {
        return servedCount.get();
    }

    public Token getCurrentServingToken() {
        return currentServingToken;
    }

    public void stopWorker() {
        isRunning.set(false);
    }

    /**
     * Synchronous manual serve action for CLI counter invocation.
     */
    public Token serveNextManual() throws QueueEmptyException, CounterUnavailableException {
        if (isBusy.get()) {
            throw new CounterUnavailableException(counterId, "Counter is currently busy serving token " 
                    + (currentServingToken != null ? currentServingToken.getFormattedTokenId() : ""));
        }

        Token token = queueManager.serveNext(counterId);
        this.currentServingToken = token;
        this.isBusy.set(true);

        // Run async completion in background thread to free up CLI prompt
        Thread serviceThread = new Thread(() -> {
            try {
                // Simulated processing time in seconds (1 min = 1 sec in simulation)
                int sleepTimeMs = (token.getEstimatedServiceMinutes() * 1000) / speedMultiplier;
                Thread.sleep(Math.max(500, sleepTimeMs));
                token.markCompleted();
                servedCount.incrementAndGet();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                currentServingToken = null;
                isBusy.set(false);
            }
        });
        serviceThread.setDaemon(true);
        serviceThread.start();

        return token;
    }

    /**
     * Continuous background worker loop (Autonomous multi-threading).
     */
    @Override
    public void run() {
        isRunning.set(true);
        System.out.printf("[%s] Desk opened and ready for service.%n", counterName);

        while (isRunning.get() && !Thread.currentThread().isInterrupted()) {
            try {
                if (queueManager.hasWaitingTokens()) {
                    isBusy.set(true);
                    Token token = queueManager.serveNext(counterId);
                    currentServingToken = token;

                    System.out.printf("🔔 [%s] Now Calling: %s (%s) for %s [Est: %d mins]%n",
                            counterName, token.getFormattedTokenId(),
                            token.getCustomer().getName(),
                            token.getServiceType().getServiceName(),
                            token.getEstimatedServiceMinutes());

                    // Simulate processing time
                    int sleepTimeMs = (token.getEstimatedServiceMinutes() * 1000) / speedMultiplier;
                    Thread.sleep(Math.max(800, sleepTimeMs));

                    token.markCompleted();
                    servedCount.incrementAndGet();

                    System.out.printf("✅ [%s] Completed Service for: %s%n",
                            counterName, token.getFormattedTokenId());

                    currentServingToken = null;
                    isBusy.set(false);
                } else {
                    // Idle wait when queue is empty
                    Thread.sleep(500);
                }
            } catch (QueueEmptyException e) {
                // Expected when queue empties
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                System.err.printf("[%s Error] %s%n", counterName, e.getMessage());
            } finally {
                currentServingToken = null;
                isBusy.set(false);
            }
        }

        System.out.printf("[%s] Desk closed.%n", counterName);
    }
}
