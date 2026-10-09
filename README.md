# 🎟️ OmniQueue Pro — Enterprise Digital Queue & Priority Management System (Java OOP)

An enterprise-grade, multi-channel **Digital Queue & Token Management Platform** built in Java using core Object-Oriented Programming (OOP) principles, Concurrent Data Structures, Multi-threaded Counter Workers, Custom Exception Handling, and a modern Multi-Terminal Web Dashboard.

---

## 📌 1. Project Overview & Problem Statement

Managing customer flow in modern public institutions (banks, clinics, airport check-ins, executive customer care) demands more than simple FIFO queueing. This project implements a **Smart Priority Queue System** featuring:
- **Anti-Starvation Dynamic SLA Aging Algorithm** (protects regular customers from indefinite queue delay caused by continuous VIP influx).
- **Skill-Based Counter Routing** (specialized service desks tailored to specific transaction categories).
- **4-in-1 Dedicated Operational Terminals** (Self-Service Kiosk, Public TV Announcement Board with Voice Speech Synthesizer, Teller Staff Workstation, and Real-Time SLA & CSAT Analytics).
- **Real-Time Concurrent Counter Simulation** powered by Java multi-threading (`ReentrantLock`, `AtomicInteger`, `Runnable` counter workers).

---

## 🏛️ 2. Core Technical Architecture & OOP Mapping

```mermaid
classDiagram
    class Customer {
        <<abstract>>
        -String customerId
        -String name
        -PriorityLevel priorityLevel
        +getPriorityLevel() PriorityLevel
        +calculateEstimatedServiceMinutes(ServiceType)* int
    }

    class RegularCustomer {
        +calculateEstimatedServiceMinutes(ServiceType) int
    }
    class SeniorCustomer {
        -int age
        +calculateEstimatedServiceMinutes(ServiceType) int
    }
    class VIPCustomer {
        -String membershipTier
        +calculateEstimatedServiceMinutes(ServiceType) int
    }

    Customer <|-- RegularCustomer
    Customer <|-- SeniorCustomer
    Customer <|-- VIPCustomer

    class Token {
        -int sequenceNumber
        -String formattedTokenId
        -Customer customer
        -ServiceType serviceType
        -LocalDateTime issueTime
        -int slaTargetMinutes
        -TokenStatus status
        +getEffectivePriorityScore() double
        +isSlaBreached() boolean
        +compareTo(Token other) int
    }

    class ServiceCounter {
        <<Runnable>>
        -int counterId
        -String counterName
        -DeskSpecialization specialization
        -AtomicBoolean isBusy
        -AtomicInteger servedCount
        +serveNextManual() Token
        +recordFeedback(CustomerFeedback)
    }

    class QueueManager {
        -PriorityQueue~Token~ priorityQueue
        -ReentrantLock lock
        +issueToken(Customer, ServiceType) Token
        +serveNextForCounter(ServiceCounter) Token
        +applyAgingTick(int minutes)
        +calculateEstimatedWaitTime(String tokenId) int
    }

    QueueManager "1" *-- "*" Token
    Token "1" *-- "1" Customer
    QueueManager "1" *-- "*" ServiceCounter
```

| OOP & Concurrency Concept | Implementation Details |
| :--- | :--- |
| **Encapsulation** | Strict private fields with defensive validations across `Customer`, `Token`, `ServiceCounter`, and `CustomerFeedback`. |
| **Inheritance & Polymorphism** | Abstract `Customer` base class extended by `RegularCustomer`, `SeniorCustomer`, and `VIPCustomer` overriding service time calculations. |
| **Abstraction & Interfaces** | `IQueueManager` interface defining clean separation between business contracts and backing data structure storage. |
| **Anti-Starvation Aging** | $\text{Effective Score} = \text{Base Rank} - \left(\frac{\text{Elapsed Wait}}{6.0}\right)$, dynamically re-ranking waiting tokens. |
| **Custom Exceptions** | `QueueAppException`, `QueueEmptyException`, `InvalidTokenException`, `CounterUnavailableException`. |
| **Multithreading** | `AtomicInteger` token sequencer, fair `ReentrantLock` for queue operations, `Runnable` counter desks running on `ExecutorService`. |

---

## 🖥️ 3. Dedicated Operational Terminals

| Terminal | Purpose & Features |
| :--- | :--- |
| **📱 Self-Service Touch Kiosk** | Interactive customer token issuer with category selection (VIP / Senior 60+ / Regular) and downloadable digital boarding passes. |
| **📺 Public TV Announcement Board** | High-visibility waiting room display with recent token calls and **Web Speech API Voice Announcements** (*"Ding Dong! Attention please: Token VIP-101 proceed to Counter 3"*). |
| **💻 Teller Desk Terminal** | Interactive teller desk interface (Desks 1, 2, 3) to call priority customers, view customer profiles, and trigger post-service CSAT ratings. |
| **📈 SLA & CSAT Analytics** | Anti-starvation matrix view, SLA breach monitor, average handling time (AHT), and live customer satisfaction leaderboard. |

---

## 🚀 4. How to Run Locally

### Quick Start (Web Dashboard)
1. Open your terminal in the project directory.
2. Compile and run:
   ```powershell
   javac -d bin (Get-ChildItem -Recurse -Filter *.java src | Select-Object -ExpandProperty FullName)
   java -cp bin com.queueapp.Main
   ```
3. Open your browser at:
   👉 **`http://localhost:8080`**

---

## 📂 5. Project Structure

```text
oops-project/
├── .gitignore
├── README.md
└── src/
    └── com/
        └── queueapp/
            ├── Main.java                          # Driver & HTTP Web Server Startup
            ├── exception/
            │   ├── CounterUnavailableException.java
            │   ├── InvalidTokenException.java
            │   ├── QueueAppException.java
            │   └── QueueEmptyException.java
            ├── model/
            │   ├── Customer.java                  # Abstract Base Model
            │   ├── CustomerFeedback.java          # CSAT Survey Model
            │   ├── DeskSpecialization.java        # Skill Enum for Counters
            │   ├── PriorityLevel.java             # VIP, Senior, Regular Enums
            │   ├── RegularCustomer.java
            │   ├── SeniorCustomer.java
            │   ├── ServiceType.java
            │   ├── Token.java                     # Dynamic SLA Aging Token
            │   ├── TokenStatus.java
            │   └── VIPCustomer.java
            ├── service/
            │   ├── CounterManager.java            # Multi-Desk Thread Pool Manager
            │   ├── IQueueManager.java             # Queue Interface
            │   ├── QueueManager.java              # Thread-Safe PriorityQueue & EWT
            │   ├── ServiceCounter.java            # Runnable Desk Worker
            │   └── TokenGeneratorService.java     # Atomic Token Generator
            ├── util/
            │   └── ConsoleFormatter.java          # ASCII CLI Formatter
            └── web/
                └── WebServer.java                 # Built-in HTTP Server & 4 Terminals
```

---

## 🔗 6. GitHub Repository
Pushed and maintained privately at:
[https://github.com/arnavvkrs1845-cell/digital-queue-token-app](https://github.com/arnavvkrs1845-cell/digital-queue-token-app)
