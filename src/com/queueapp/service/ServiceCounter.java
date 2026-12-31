package com.queueapp.service;

import com.queueapp.db.DatabaseManager;
import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.exception.QueueEmptyException;
import com.queueapp.model.CustomerFeedback;
import com.queueapp.model.DeskSpecialization;
import com.queueapp.model.Token;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Represents a specialized Service Counter desk with skill-based routing,
 * live CSAT tracking, and autonomous execution.
 */
public class ServiceCounter implements Runnable {
    private final int counterId;
    private final String counterName;
    private final DeskSpecialization specialization;
    private final QueueManager queueManager;
    private final AtomicBoolean isRunning;
    private final AtomicBoolean isBusy;
    private final AtomicInteger servedCount;
    private final AtomicInteger totalHandlingMinutes;
    private final AtomicInteger csatScoreSum;
    private final AtomicInteger csatCount;
    private final int speedMultiplier;

    private volatile Token currentServingToken;

    public ServiceCounter(int counterId, String counterName, DeskSpecialization specialization, QueueManager queueManager, int speedMultiplier) {
        this.counterId = counterId;
        this.counterName = counterName;
        this.specialization = specialization;
        this.queueManager = queueManager;
        this.speedMultiplier = Math.max(1, speedMultiplier);
        this.isRunning = new AtomicBoolean(false);
        this.isBusy = new AtomicBoolean(false);
        this.servedCount = new AtomicInteger(0);
        this.totalHandlingMinutes = new AtomicInteger(0);
        this.csatScoreSum = new AtomicInteger(0);
        this.csatCount = new AtomicInteger(0);
    }

    public int getCounterId() {
        return counterId;
    }

    public String getCounterName() {
        return counterName;
    }

    public DeskSpecialization getSpecialization() {
        return specialization;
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

    public double getAverageHandlingTimeMinutes() {
        int count = servedCount.get();
        if (count == 0) return 0.0;
        return (double) totalHandlingMinutes.get() / count;
    }

    public double getAverageCsat() {
        int count = csatCount.get();
        if (count == 0) return 5.0; // Default baseline
        return (double) csatScoreSum.get() / count;
    }

    public int getCsatScoreSum() {
        return csatScoreSum.get();
    }

    public int getCsatCount() {
        return csatCount.get();
    }

    public void recordFeedback(CustomerFeedback feedback) {
        if (feedback != null) {
            csatScoreSum.addAndGet(feedback.getRatingStars());
            csatCount.incrementAndGet();
        }
    }

    public void stopWorker() {
        isRunning.set(false);
    }

    public Token serveNextManual() throws QueueEmptyException, CounterUnavailableException {
        if (!isBusy.compareAndSet(false, true)) {
            throw new CounterUnavailableException(counterId, "Counter is currently busy serving token "
                    + (currentServingToken != null ? currentServingToken.getFormattedTokenId() : ""));
        }

        Token token;
        try {
            token = queueManager.serveNextForCounter(this);
        } catch (QueueEmptyException | CounterUnavailableException | RuntimeException e) {
            isBusy.set(false);
            throw e;
        }
        this.currentServingToken = token;

        Thread serviceThread = new Thread(() -> {
            try {
                int sleepTimeMs = (token.getEstimatedServiceMinutes() * 1000) / speedMultiplier;
                Thread.sleep(Math.max(500, sleepTimeMs));
                token.markCompleted();
                servedCount.incrementAndGet();
                totalHandlingMinutes.addAndGet(token.getEstimatedServiceMinutes());
                // Auto-generate realistic baseline CSAT if not manually submitted
                if (token.getFeedback() == null) {
                    int stars = token.isSlaBreached() ? 3 : (Math.random() > 0.3 ? 5 : 4);
                    token.setFeedback(new CustomerFeedback(stars, "Auto-recorded service rating"));
                    recordFeedback(token.getFeedback());
                }
                try {
                    DatabaseManager.getInstance().updateTokenCompleted(token);
                    DatabaseManager.getInstance().saveCounter(this);
                    if (token.getFeedback() != null) {
                        DatabaseManager.getInstance().saveFeedback(token.getFormattedTokenId(), token.getFeedback(), counterId, token.getCustomer().getName());
                    }
                } catch (Exception ignored) {}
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

    @Override
    public void run() {
        isRunning.set(true);
        System.out.printf("[%s - %s] Desk opened and ready.%n", counterName, specialization.getDisplayName());

        while (isRunning.get() && !Thread.currentThread().isInterrupted()) {
            try {
                if (queueManager.hasWaitingTokens()) {
                    isBusy.set(true);
                    Token token = queueManager.serveNextForCounter(this);
                    currentServingToken = token;

                    System.out.printf("🔔 [%s] Now Calling: %s (%s) for %s [Est: %d mins]%n",
                            counterName, token.getFormattedTokenId(),
                            token.getCustomer().getName(),
                            token.getServiceType().getServiceName(),
                            token.getEstimatedServiceMinutes());

                    int sleepTimeMs = (token.getEstimatedServiceMinutes() * 1000) / speedMultiplier;
                    Thread.sleep(Math.max(800, sleepTimeMs));

                    token.markCompleted();
                    servedCount.incrementAndGet();
                    totalHandlingMinutes.addAndGet(token.getEstimatedServiceMinutes());

                    // CSAT evaluation (preserve manually submitted feedback if present)
                    if (token.getFeedback() == null) {
                        int stars = token.isSlaBreached() ? 3 : (Math.random() > 0.25 ? 5 : 4);
                        token.setFeedback(new CustomerFeedback(stars, "Automated customer survey"));
                        recordFeedback(token.getFeedback());
                    }
                    int stars = token.getFeedback().getRatingStars();

                    try {
                        DatabaseManager.getInstance().updateTokenCompleted(token);
                        DatabaseManager.getInstance().saveCounter(this);
                        DatabaseManager.getInstance().saveFeedback(token.getFormattedTokenId(), token.getFeedback(), counterId, token.getCustomer().getName());
                    } catch (Exception ignored) {}

                    System.out.printf("✅ [%s] Completed Service for: %s (CSAT: %d★)%n",
                            counterName, token.getFormattedTokenId(), stars);

                    currentServingToken = null;
                    isBusy.set(false);
                } else {
                    Thread.sleep(500);
                }
            } catch (QueueEmptyException e) {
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
