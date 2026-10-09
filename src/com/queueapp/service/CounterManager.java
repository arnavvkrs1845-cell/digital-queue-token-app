package com.queueapp.service;

import com.queueapp.exception.CounterUnavailableException;
import com.queueapp.model.DeskSpecialization;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages all ServiceCounter instances and their thread lifecycle with skill profiles.
 */
public class CounterManager {
    private final Map<Integer, ServiceCounter> countersMap;
    private final QueueManager queueManager;
    private ExecutorService threadPool;
    private boolean isSimulationRunning;

    public CounterManager(QueueManager queueManager, int speedMultiplier) {
        this.queueManager = queueManager;
        this.countersMap = new ConcurrentHashMap<>();
        this.isSimulationRunning = false;

        // Configure realistic dedicated counters with domain specializations
        ServiceCounter c1 = new ServiceCounter(1, "Desk 1: Express Fast-Track", DeskSpecialization.EXPRESS_CASH, queueManager, speedMultiplier);
        ServiceCounter c2 = new ServiceCounter(2, "Desk 2: Senior & Assisted Care", DeskSpecialization.SENIOR_ASSISTED_CARE, queueManager, speedMultiplier);
        ServiceCounter c3 = new ServiceCounter(3, "Desk 3: Wealth & Loan Advisory", DeskSpecialization.WEALTH_AND_LOAN_ADVISORY, queueManager, speedMultiplier);

        countersMap.put(1, c1);
        countersMap.put(2, c2);
        countersMap.put(3, c3);

        queueManager.setActiveCounterCount(countersMap.size());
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
