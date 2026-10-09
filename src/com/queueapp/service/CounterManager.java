package com.queueapp.service;

import com.queueapp.exception.CounterUnavailableException;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages all ServiceCounter instances and their thread lifecycle.
 */
public class CounterManager {
    private final Map<Integer, ServiceCounter> countersMap;
    private final QueueManager queueManager;
    private ExecutorService threadPool;
    private boolean isSimulationRunning;

    public CounterManager(QueueManager queueManager, int counterCount, int speedMultiplier) {
        this.queueManager = queueManager;
        this.countersMap = new ConcurrentHashMap<>();
        this.isSimulationRunning = false;

        for (int i = 1; i <= counterCount; i++) {
            ServiceCounter counter = new ServiceCounter(i, "Counter Desk #" + i, queueManager, speedMultiplier);
            countersMap.put(i, counter);
        }
        queueManager.setActiveCounterCount(counterCount);
    }

    public synchronized void startSimulation() {
        if (isSimulationRunning) {
            return;
        }

        threadPool = Executors.newFixedThreadPool(countersMap.size());
        for (ServiceCounter counter : countersMap.values()) {
            threadPool.submit(counter);
        }
        isSimulationRunning = true;
    }

    public synchronized void stopSimulation() {
        if (!isSimulationRunning) {
            return;
        }

        for (ServiceCounter counter : countersMap.values()) {
            counter.stopWorker();
        }

        if (threadPool != null) {
            threadPool.shutdownNow();
        }
        isSimulationRunning = false;
    }

    public boolean isSimulationRunning() {
        return isSimulationRunning;
    }

    public ServiceCounter getCounter(int counterId) throws CounterUnavailableException {
        ServiceCounter counter = countersMap.get(counterId);
        if (counter == null) {
            throw new CounterUnavailableException(counterId, "Counter does not exist.");
        }
        return counter;
    }

    public Collection<ServiceCounter> getAllCounters() {
        return Collections.unmodifiableCollection(countersMap.values());
    }

    public int getActiveCounterCount() {
        return countersMap.size();
    }
}
