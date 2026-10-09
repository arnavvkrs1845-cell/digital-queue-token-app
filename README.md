# 🎟️ Digital Queue & Token Management System (Java OOP)

An enterprise-grade, multi-threaded **Digital Queue Token Application** built in Java using core Object-Oriented Programming (OOP) paradigms, robust Custom Exception Handling, Concurrent Data Structures, and Multi-threaded Counter Service Simulation.

---

## 📌 1. Project Overview & Problem Statement

In public service environments (banks, clinics, airports, customer care centers), managing customer influx fairly and efficiently is crucial. This project implements a **Smart Digital Token & Priority Queueing System** that handles token generation, dynamic priority scheduling (VIP, Senior Citizen, Regular), real-time estimated wait time calculation, concurrent multi-desk serving, and live queue status dashboards.

### 🌟 Key Highlights & Objectives
- **Token Generation**: Unique auto-incrementing tokens with service category tags.
- **Priority Queueing**: Priority-weighted customer dispatch using `java.util.PriorityQueue` & custom comparators.
- **Estimated Waiting Time (EWT)**: Dynamic computation based on service duration history and active counters.
- **Concurrent Counter Simulation**: Multi-threaded counter desks servicing tokens concurrently with thread-safety.
- **Robust Exception Handling**: Domain-specific custom exceptions preventing invalid state transitions.
- **Interactive Console / UI**: Clean CLI interface with real-time status reporting.

---

## 🏗️ 2. OOP & Technical Concepts Mapping

| Concept | Implementation in Project |
| :--- | :--- |
| **Encapsulation** | `Customer`, `Token`, `ServiceCounter` classes with private fields and validated getters/setters. |
| **Inheritance & Polymorphism** | Abstract base `Customer` with `RegularCustomer`, `SeniorCustomer`, `VIPCustomer` overriding priority behaviors & service time weights. |
| **Abstraction & Interfaces** | `QueueService`, `TokenGenerator`, and `DisplayNotifier` interfaces decoupling implementation details. |
| **Data Structures** | `PriorityQueue<Token>` for prioritized processing, `LinkedList<Token>` for FIFO fallback, `ConcurrentHashMap` for active counters. |
| **Custom Exception Handling** | `QueueEmptyException`, `InvalidTokenException`, `CounterBusyException`, `CounterNotFoundException`. |
| **Multithreading & Concurrency** | `ExecutorService` / `Thread` representing service counters; `AtomicInteger` for thread-safe token numbers; synchronization/locks for queue safety. |

---

## 🏛️ 3. Architecture & Class Diagram

```mermaid
classDiagram
    class Customer {
        <<abstract>>
        -String customerId
        -String name
        -PriorityLevel priorityLevel
        +getPriorityLevel() PriorityLevel
        +getEstimatedServiceTime() int*
    }

    class RegularCustomer {
        +getEstimatedServiceTime() int
    }
    class SeniorCustomer {
        +getEstimatedServiceTime() int
    }
    class VIPCustomer {
        +getEstimatedServiceTime() int
    }

    Customer <|-- RegularCustomer
    Customer <|-- SeniorCustomer
    Customer <|-- VIPCustomer

    class Token {
        -int tokenNumber
        -Customer customer
        -ServiceType serviceType
        -LocalDateTime issueTime
        -TokenStatus status
        +compareTo(Token other) int
    }

    class QueueManager {
        -PriorityQueue~Token~ tokenQueue
        -List~ServiceCounter~ counters
        -ReentrantLock queueLock
        +generateToken(Customer, ServiceType) Token
        +serveNextCustomer(int counterId) Token
        +calculateEstimatedWaitTime(Token) int
        +getQueueStatus() QueueStatusReport
    }

    class ServiceCounter {
        <<Runnable>>
        -int counterId
        -String counterName
        -boolean isAvailable
        -Token currentToken
        +run()
        +serveToken(Token)
    }

    QueueManager "1" *-- "*" Token
    Token "1" *-- "1" Customer
    QueueManager "1" *-- "*" ServiceCounter
```

---

## 📂 4. Proposed Project Structure

```text
oops-project/
├── README.md
└── src/
    └── com/
        └── queueapp/
            ├── Main.java                          # Main Driver Application / Interactive Menu
            ├── model/
            │   ├── Customer.java                  # Abstract Customer Base Class
            │   ├── RegularCustomer.java           # Concrete Regular Customer
            │   ├── SeniorCustomer.java            # Concrete Senior Customer
            │   ├── VIPCustomer.java               # Concrete VIP Customer
            │   ├── Token.java                     # Token Entity with Comparable implementation
            │   ├── PriorityLevel.java             # Enum: VIP, SENIOR, REGULAR
            │   ├── ServiceType.java               # Enum: DEPOSIT, WITHDRAWAL, LOAN_CONSULTATION, etc.
            │   └── TokenStatus.java               # Enum: PENDING, SERVING, COMPLETED, CANCELLED
            ├── service/
            │   ├── IQueueManager.java             # Interface for Queue Management
            │   ├── QueueManager.java              # PriorityQueue operations, locking, wait time logic
            │   ├── ServiceCounter.java            # Thread / Runnable counter worker
            │   └── TokenGeneratorService.java     # Thread-safe Atomic token generator
            ├── exception/
            │   ├── QueueEmptyException.java       # When attempting to serve from empty queue
            │   ├── InvalidTokenException.java     # When token lookup fails or is malformed
            │   └── CounterUnavailableException.java # When counter is offline or busy
            └── util/
                ├── ConsoleFormatter.java          # ASCII box drawing and colorful terminal status
                └── TimeEstimator.java             # Mathematical calculation for wait times
```

---

## 🚀 5. Step-by-Step Implementation Roadmap

### **Step 1: Define Enums & Domain Models**
- Create `PriorityLevel` (`VIP = 1`, `SENIOR = 2`, `REGULAR = 3`).
- Create `ServiceType` with base duration (e.g. `CASH_DEPOSIT: 3 mins`, `ACCOUNT_OPENING: 10 mins`).
- Build abstract `Customer` class and extend into `RegularCustomer`, `SeniorCustomer`, `VIPCustomer`.
- Build `Token` class implementing `Comparable<Token>` based on priority level and timestamp (FIFO within same priority).

### **Step 2: Custom Exception Handling Framework**
- Define `QueueAppException` (checked base exception) and specific sub-exceptions (`QueueEmptyException`, `InvalidTokenException`, `CounterUnavailableException`).
- Ensure all business methods throw explicit exceptions with clear diagnostic messages.

### **Step 3: Core Queue Logic & Thread-Safe Token Generation**
- Implement `TokenGeneratorService` using `AtomicInteger` for unique sequential IDs.
- Implement `QueueManager` using `PriorityQueue<Token>` guarded by explicit locks (`ReentrantLock` or `synchronized`).
- Implement algorithm for **Estimated Waiting Time (EWT)**:
  $$\text{EWT} = \frac{\sum (\text{Service Times of Preceding Tokens})}{\text{Active Available Counters}}$$

### **Step 4: Multi-threaded Counter Simulation**
- Implement `ServiceCounter` as a `Runnable` or `Callable` worker thread.
- Counters simulate processing tokens concurrently with simulated delays (`Thread.sleep()`).
- Handle graceful counter start, pause, and shutdown.

### **Step 5: Interactive CLI Dashboard & Status Visualizer**
- Interactive console with options:
  1. 🎫 Issue New Token (Prompt customer type & service required).
  2. ⚡ Call Next Token (For a specific counter or auto-dispatch).
  3. 📊 View Live Queue Status (Total waiting, breakdown by priority, active counters).
  4. ⏱️ Check Estimated Waiting Time for a Token.
  5. 🤖 Run Automated Multi-threaded Simulation Mode.
  6. 🚪 Exit.

---

## 💻 6. How to Build and Run

### Prerequisites
- **Java Development Kit (JDK)**: Version 11 or higher (JDK 17/21 recommended)

### Compilation
```powershell
javac -d bin src/com/queueapp/**/*.java src/com/queueapp/*.java
```

### Execution
```powershell
java -cp bin com.queueapp.Main
```

---

## 🧪 7. Sample Execution Demonstration

```text
=============================================================
           DIGITAL QUEUE TOKEN MANAGEMENT SYSTEM
=============================================================
[1] Issue New Token
[2] Serve Next Customer (Manual Counter)
[3] Display Queue Status & Active Counters
[4] Query Estimated Waiting Time
[5] Launch Multi-threaded Auto-Simulation Mode
[6] Exit
-------------------------------------------------------------
Enter Choice: 1

Customer Name: Alice Johnson
Customer Category [1: VIP | 2: Senior | 3: Regular]: 1
Service Category [1: Quick Cash | 2: Loan Advisory | 3: Account Setup]: 2

[SUCCESS] Token Generated!
  -> Token ID: VIP-101
  -> Customer: Alice Johnson (VIP Priority)
  -> Service: Loan Advisory (Est: 8 mins)
  -> Queue Position: 1
  -> Estimated Wait Time: ~0 mins (Counter 1 ready)
=============================================================
```
