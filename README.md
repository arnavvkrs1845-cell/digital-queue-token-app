# OmniQueue Pro — Digital Queue & Priority Management System (Java OOP)

[![CI](https://github.com/arnavvkrs1845-cell/digital-queue-token-app/actions/workflows/ci.yml/badge.svg)](https://github.com/arnavvkrs1845-cell/digital-queue-token-app/actions)

A thread-safe **Digital Queue & Token Management System** built in **Java** demonstrating core Object-Oriented Programming (OOP) principles, concurrent data structures, multi-threaded counter workers, custom exception handling, MySQL persistence (JDBC), and a multi-terminal web dashboard.

---

## 1. Project Overview

Managing customer flow in banks, clinics, airports, and service centers requires more than simple FIFO queueing. OmniQueue Pro implements a **Smart Priority Queue System** with:
- **Anti-Starvation Dynamic SLA Aging** — prevents regular customers from being indefinitely delayed by continuous VIP arrivals.
- **Skill-Based Counter Routing** — matches service desks to specialized transaction categories while prioritizing SLA-breached and VIP tokens.
- **Multi-Terminal Web Dashboard** — Self-Service Kiosk, Voice-Enabled Public TV Display, Teller Desk Workstation, and SLA & CSAT Analytics powered by a built-in Java `HttpServer` REST API.
- **Dual Persistence** — live **MySQL (JDBC)** storage plus automatic SQL transaction logging to `database_inserts.sql` when running offline.

---

## 2. Architecture & OOP Design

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

| Concept | Implementation |
| :--- | :--- |
| **Encapsulation** | Private fields with validation across `Customer`, `Token`, `ServiceCounter`, and `CustomerFeedback`. |
| **Inheritance & Polymorphism** | Abstract `Customer` base class extended by `RegularCustomer`, `SeniorCustomer`, and `VIPCustomer` overriding service-time calculations. |
| **Abstraction & Interfaces** | `IQueueManager` decouples queue contracts from storage implementation. |
| **Anti-Starvation Aging** | `Effective Score = Base Rank - (Elapsed Wait Minutes / 6.0)`, dynamically re-ranking waiting tokens. |
| **Custom Exceptions** | `QueueAppException`, `QueueEmptyException`, `InvalidTokenException`, `CounterUnavailableException`. |
| **Concurrency** | `AtomicInteger` token sequencer, fair `ReentrantLock` queue operations, atomic `compareAndSet` desk claiming, and `Runnable` counter workers. |

---

## 3. Operational Terminals

| Terminal | Purpose |
| :--- | :--- |
| **Self-Service Touch Kiosk** | Issue tokens across VIP / Senior (60+) / Regular tiers with digital boarding passes. |
| **Public TV Announcement Board** | Waiting-room display with recent calls and Web Speech API voice announcements. |
| **Teller Desk Terminal** | Desk workstation (Counters 1–3) to call prioritized customers and record CSAT ratings. |
| **SLA & CSAT Analytics** | Anti-starvation matrix, SLA breach monitor, average handling time (AHT), and desk leaderboard. |

---

## 4. Database Setup & Running Locally

### Prerequisites
- **JDK 17+**
- **MySQL 8.0+** *(optional — if MySQL is offline, transactions are still logged to `database_inserts.sql`)*

### Database Configuration
Create the schema using [schema.sql](schema.sql), then configure credentials via environment variables (or Java `-D` system properties):

| Env Variable | System Property | Default |
| :--- | :--- | :--- |
| `DB_HOST` | `db.host` | `localhost` |
| `DB_PORT` | `db.port` | `3306` |
| `DB_NAME` | `db.name` | `queue_system_db` |
| `DB_USER` | `db.user` | `root` |
| `DB_PASSWORD` | `db.password` | *(empty)* |

```powershell
# Load schema (optional if letting DatabaseManager auto-create tables)
Get-Content schema.sql | mysql -u root -p
```

### Compile & Run

**Windows (PowerShell):**
```powershell
javac -cp "lib/*" -d bin (Get-ChildItem -Recurse -Filter *.java src | Select-Object -ExpandProperty FullName)
$env:DB_PASSWORD = "your_mysql_password"
java -cp "bin;lib/*" com.queueapp.Main
```

**macOS / Linux:**
```bash
javac -cp "lib/*" -d bin $(find src -name "*.java")
DB_PASSWORD="your_mysql_password" java -cp "bin:lib/*" com.queueapp.Main
```

Open **`http://localhost:8080`** in your browser.

---

## 5. Project Structure

```text
digital-queue-token-app/
├── .github/workflows/ci.yml           # GitHub Actions Java build verification
├── README.md
├── schema.sql                         # MySQL DDL (tables, indexes, analytical views, seed desks)
├── lib/
│   └── mysql-connector-j.jar          # MySQL JDBC Driver
├── web/
│   └── index.html                     # Multi-terminal web dashboard UI
└── src/com/queueapp/
    ├── Main.java                      # CLI driver & embedded HTTP server launcher
    ├── db/
    │   └── DatabaseManager.java       # Thread-safe MySQL JDBC & SQL file logger
    ├── exception/                     # Custom exception hierarchy
    ├── model/                         # Customer hierarchy, Token, Feedback, enums
    ├── service/                       # QueueManager, ServiceCounter, CounterManager, TokenGenerator
    ├── util/
    │   └── ConsoleFormatter.java      # CLI table formatting
    └── web/
        └── WebServer.java             # Built-in HttpServer REST API & static file handler
```

---

## 6. Repository

Publicly available at: [github.com/arnavvkrs1845-cell/digital-queue-token-app](https://github.com/arnavvkrs1845-cell/digital-queue-token-app)
