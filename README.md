# Concurrent Balance Service — Senior Java Developer Challenge

A high-performance, thread-safe, and idempotent financial balance management service built with **Java** and **Spring Boot**.

Designed specifically to handle high-concurrency workloads accurately, predictably, and reliably without lost updates, negative balances, dirty reads, or deadlocks.

---

## Table of Contents
- [1. Architecture](#1-architecture)
  - [System Overview](#system-overview)
  - [Main Components](#main-components)
- [2. Concurrency & Thread Safety](#2-concurrency--thread-safety)
  - [How Thread Safety is Guaranteed](#how-thread-safety-is-guaranteed)
  - [Why Fine-Grained Locking Was Chosen](#why-fine-grained-locking-was-chosen)
  - [Concurrent Operations on the Same Account](#concurrent-operations-on-the-same-account)
  - [Zero Inter-Account Contention](#zero-inter-account-contention)
- [3. Idempotency](#3-idempotency)
  - [How Duplicate Transactions are Prevented](#how-duplicate-transactions-are-prevented)
  - [Handling Concurrent Duplicate Requests](#handling-concurrent-duplicate-requests)
  - [Conflicting Duplicate Parameters](#conflicting-duplicate-parameters)
  - [Failed Transaction Retries](#failed-transaction-retries)
- [4. Transfer Atomicity & Deadlock Prevention](#4-transfer-atomicity--deadlock-prevention)
  - [Guaranteeing Transfer Atomicity](#guaranteeing-transfer-atomicity)
  - [Deadlock Risk Analysis](#deadlock-risk-analysis)
  - [Deadlock Prevention via Canonical Lock Ordering](#deadlock-prevention-via-canonical-lock-ordering)
- [5. Same-Account Transfer Decision](#5-same-account-transfer-decision)
- [6. Consistency Invariants & Defensive Design](#6-consistency-invariants--defensive-design)
- [7. Technology Choices & Trade-off Analysis](#7-technology-choices--trade-off-analysis)
  - [In-Memory Concurrency vs Database vs Distributed Locking](#in-memory-concurrency-vs-database-vs-distributed-locking)
- [8. Testing Suite & Scenarios](#8-testing-suite--scenarios)
- [9. How to Build and Run](#9-how-to-build-and-run)
  - [Build and Run Tests](#build-and-run-tests)
  - [Run Application](#run-application)
  - [REST API Reference](#rest-api-reference)

---

## 1. Architecture

### System Overview
The service follows clean hexagonal/layered architectural boundaries:
```
[ HTTP REST Layer / API Clients ]
               │
               ▼
   [ BalanceService Interface ]
               │
               ▼
 [ DefaultBalanceService (Coordinator) ]
        │                       │
        ▼                       ▼
 [ IdempotencyRegistry ]   [ AccountRepository ]
        │                       │
        ▼                       ▼
 [ TransactionRecord ]        [ Account Domain Model ]
                             (ReentrantReadWriteLock)
```

### Main Components
1. **`BalanceService` (Core Interface)**: The domain contract specified by the challenge (`credit`, `debit`, `transfer`, `getBalance`).
2. **`DefaultBalanceService`**: The primary coordinator. Orchestrates input validation, idempotency lifecycles, fine-grained lock acquisition, canonical deadlock-free ordering, and state mutations.
3. **`Account`**: Rich domain entity encapsulating the account state (`id`, `balance`) and a dedicated fair `ReentrantReadWriteLock`. Enforces defensive invariants such as `assertWriteLockHeld()` and `Math.addExact(...)` to prevent arithmetic overflow.
4. **`IdempotencyRegistry` & `TransactionRecord`**: Thread-safe registry backed by `ConcurrentHashMap` managing transaction execution state (`PENDING`, `SUCCESS`, `FAILED`) and a `CompletableFuture<Void>` for concurrent duplicate coordination.
5. **`AccountRepository`**: Storage abstraction for retrieving and persisting accounts (in-memory concurrent implementation with zero external dependencies).
6. **REST Controllers & Exception Handling**: `BalanceController`, `AccountController`, and `GlobalExceptionHandler` mapping domain exceptions (`AccountNotFoundException`, `InsufficientBalanceException`, `IdempotencyConflictException`, `SameAccountTransferException`, `InvalidAmountException`) to appropriate HTTP status codes (200, 201, 400, 404, 409).

---

## 2. Concurrency & Thread Safety

### How Thread Safety is Guaranteed
Thread safety is achieved using **fine-grained per-account `ReentrantReadWriteLock` instances**:
- **Read Operations (`getBalance`)**: Acquire `account.getRwLock().readLock()`. Multiple threads can read an account's balance concurrently with zero lock contention.
- **Write Operations (`credit`, `debit`)**: Acquire `account.getRwLock().writeLock()`. Mutually exclusive; ensures atomic modifications to balance.
- **Compound Operations (`transfer`)**: Acquire the `writeLock` on both source and destination accounts simultaneously under strict canonical ordering.
- **Defensive Check**: `Account.credit()` and `Account.debit()` verify `rwLock.isWriteLockedByCurrentThread()`, guaranteeing at the compiler and runtime level that no code path can ever mutate balance outside the protected critical section.

### Why Fine-Grained Locking Was Chosen
1. **Maximum Concurrency**: Unlike a global lock or synchronized service methods that would bottleneck the entire application to a single thread, per-account locking allows thousands of operations on independent accounts to execute completely in parallel.
2. **Reader-Writer Optimization**: Read operations do not block other readers, providing high throughput for balance queries.
3. **Fairness**: Initialized with `new ReentrantReadWriteLock(true)` (fair mode), ensuring FIFO queueing under heavy thread contention and eliminating thread starvation.

### Concurrent Operations on the Same Account
When multiple concurrent requests target the same account:
1. Thread 1 acquires `writeLock`.
2. Other threads queue in FIFO order.
3. Thread 1 validates balance, updates balance, and releases the lock in a `finally` block.
4. Next thread acquires the lock and evaluates the fresh, consistent balance.
5. If Thread 1 spent available funds, subsequent threads attempting to debit fail predictably with `InsufficientBalanceException`. **Negative balances and lost updates are physically impossible.**

### Zero Inter-Account Contention
Operations on independent accounts (e.g., Thread 1 modifying Account A, Thread 2 modifying Account B) operate on distinct `ReentrantReadWriteLock` instances and **never block each other**.

---

## 3. Idempotency

### How Duplicate Transactions are Prevented
Each financial operation requires a unique `transactionId`.
1. Before modifying account balances, `DefaultBalanceService` registers a `TransactionRecord` with status `PENDING` into `IdempotencyRegistry` via `ConcurrentHashMap.putIfAbsent(transactionId, record)`.
2. If `putIfAbsent` returns `null`, the current thread is the **initiator/leader**. It executes the operation, updates status to `SUCCESS` (or `FAILED`), and completes the record's `CompletableFuture`.
3. If `putIfAbsent` returns an existing record, the request is a duplicate (sequential retry or concurrent race).

### Handling Concurrent Duplicate Requests
If multiple threads submit the same `transactionId` concurrently:
1. Exactly **one** thread wins `putIfAbsent` and executes the balance mutation.
2. The remaining threads receive the existing `TransactionRecord`.
3. They first validate that the incoming parameters match the existing transaction (`validateMatches`).
4. They wait on `existing.awaitCompletion(...)` which blocks on `completionFuture.get(timeout, unit)`.
5. When the leader finishes, all awaiting threads unblock simultaneously and return cleanly without modifying the balance again.
6. The balance is incremented or debited **exactly once**, regardless of how many threads submit the request simultaneously.

### Conflicting Duplicate Parameters
If an incoming request provides an existing `transactionId` but with different parameters (different amount, different account, or different operation type), it is immediately rejected with `IdempotencyConflictException` without altering any state.

### Failed Transaction Retries
If a transaction fails due to a business invariant (e.g., `InsufficientBalanceException` when debiting an underfunded account), the `TransactionRecord` transitions to `FAILED` and records the exception. Any subsequent retries with the same `transactionId` immediately rethrow the recorded failure rather than re-evaluating, maintaining strict state history.

---

## 4. Transfer Atomicity & Deadlock Prevention

### Guaranteeing Transfer Atomicity
Transferring funds from Account A to Account B must be atomic: money cannot leave A without reaching B, and intermediate states must not be visible.
1. The service acquires `writeLock` for both Account A and Account B before modifying any state.
2. Inside the nested critical section:
   ```java
   source.debit(amount);      // Checks balance and deducts
   destination.credit(amount); // Adds to destination
   ```
3. If source balance is insufficient, `source.debit()` throws `InsufficientBalanceException` before destination is touched.
4. Both locks are unlocked in inverse order in `finally` blocks.
5. Because concurrent balance reads acquire `readLock`, no reading thread can observe an intermediate state where funds were deducted from A but not yet added to B.

### Deadlock Risk Analysis
In a naive implementation:
- Thread 1: `transfer("A", "B", 100)` -> locks A, attempts to lock B.
- Thread 2: `transfer("B", "A", 50)` -> locks B, attempts to lock A.
- Result: **Deadlock** (circular wait condition: Coffman condition #4).

### Deadlock Prevention via Canonical Lock Ordering
We eliminate deadlock by enforcing a global **Canonical Lock Ordering** based on the lexicographical comparison of account IDs:
```java
Account firstLockAccount;
Account secondLockAccount;

if (sourceAccountId.compareTo(destinationAccountId) < 0) {
    firstLockAccount = source;
    secondLockAccount = destination;
} else {
    firstLockAccount = destination;
    secondLockAccount = source;
}

firstLockAccount.getRwLock().writeLock().lock();
try {
    secondLockAccount.getRwLock().writeLock().lock();
    try {
        source.debit(amount);
        destination.credit(amount);
    } finally {
        secondLockAccount.getRwLock().writeLock().unlock();
    }
} finally {
    firstLockAccount.getRwLock().writeLock().unlock();
}
```
**Mathematical Proof of Deadlock Freedom**:
Since `sourceAccountId.equals(destinationAccountId)` is rejected, `compareTo` is strictly asymmetric. All threads, regardless of whether transferring from A to B or B to A, will ALWAYS acquire the lock for `"A"` first, and the lock for `"B"` second.
Because all threads acquire locks in the exact same order, **a cycle in the resource allocation graph cannot form**. Deadlock is mathematically impossible.

---

## 5. Same-Account Transfer Decision

### Scenario
```java
transfer("A", "A", 100, "TX-100")
```

### Architectural Decision
The service rejects same-account transfers with a `SameAccountTransferException` (HTTP 400 Bad Request).

### Rationale
1. **Semantic Meaning**: A financial transfer is fundamentally a reallocation of economic value between two distinct accounting entities. Transferring to self without purpose is indicative of a client-side bug, incorrect form submission, or fraudulent attempt.
2. **Deadlock / Reentrancy Traps**: If source equals destination, acquiring two locks sequentially on the same account risks either double-locking self (if locks are non-reentrant) or unnecessary locking overhead and meaningless double-entry bookkeeping.
3. **Financial Invariants & Auditability**: Double-entry bookkeeping requires balanced debit and credit entries across distinct accounts. Rejecting self-transfers protects ledger integrity and produces clear audit trails.

---

## 6. Consistency Invariants & Defensive Design

| Invariant | Enforcement Mechanism |
|---|---|
| **No Negative Balance** | `account.debit()` checks `balance < amount` while holding the write lock; throws `InsufficientBalanceException`. |
| **No Lost Updates** | All balance mutations are serialized per account via `ReentrantReadWriteLock`. |
| **No Arithmetic Overflow** | `Math.addExact(...)` is used on credits to prevent silent `long` integer wrap-around. |
| **Strict Positive Amounts** | Amounts `<= 0` are rejected immediately with `InvalidAmountException`. |
| **Atomic Transfers** | Source debit and destination credit execute inside a joint dual-lock critical section. |
| **Total Money Conservation** | In a closed system of transfers, $\sum \text{Balance}_i = \text{Constant}$. Verified in concurrent stress tests. |
| **Linearizable Reads** | `getBalance()` acquires `readLock`, preventing dirty reads during transfers or debits. |

---

## 7. Technology Choices & Trade-off Analysis

The challenge specification explicitly mentions that adding unnecessary infrastructure is not required, and simple, well-designed solutions are preferred. Here is the engineering trade-off comparison:

| Approach | Latency & Throughput | Deadlock Characteristics | Idempotency & Fault Tolerance | Trade-offs & Limitations |
|---|---|---|---|---|
| **In-Memory Java Concurrency (Chosen)** | Ultra-low latency (< 1 μs per operation), millions ops/sec; zero network I/O. | Deadlock-free via deterministic lock ordering in code. | Atomic in-memory registry with `CompletableFuture` leader-follower coordination. | In-memory state is volatile on JVM restart. Ideal for ultra-fast matching engines, high-speed ledgers, or systems with Write-Ahead Logging (WAL). |
| **RDBMS (Pessimistic Locking `SELECT FOR UPDATE`)** | Higher latency (5–20 ms per operation); limited by DB connection pool and disk I/O. | Susceptible to RDBMS deadlocks unless application-level lock sorting is strictly enforced; requires DB deadlock retry loop. | ACID transactions + unique constraint on `transaction_id`. Persistent across restarts. | Lower throughput; DB becomes single point of serialization and contention under high concurrency. |
| **Optimistic Locking (`@Version` / CAS)** | High throughput under low contention. | No deadlocks. | Rollback on version collision. | Terrible performance under high contention on hot accounts (causes cascading `OptimisticLockException` retries). |
| **Distributed (Redis Redlock / Kafka)** | Distributed across cluster; 2–5 ms latency. | Complex TTL and split-brain recovery edge cases. | Distributed deduplication table with TTL. | High operational complexity, eventual consistency overhead, and operational maintenance. |

---

## 8. Testing Suite & Scenarios

The test suite includes 28 tests across 4 dedicated test classes covering all functional, edge-case, concurrent, and REST scenarios:

1. **`BalanceServiceCorrectnessTest`**:
   - Credit, Debit, and Transfer basic flows matching prompt examples.
   - Rejection of invalid amounts (`<= 0`).
   - Unknown account handling (`AccountNotFoundException`).
   - Same-account transfer rejection (`SameAccountTransferException`).
   - Parameter null/blank validation.

2. **`BalanceServiceIdempotencyTest`**:
   - Sequential duplicate credit, debit, and transfer requests.
   - Concurrent duplicate requests: **50 threads** simultaneously submit the exact same transaction ID; verified that exactly one balance mutation occurs.
   - Replaying failed transaction outcomes on retry.
   - Rejection of mismatched parameters with `IdempotencyConflictException`.

3. **`BalanceServiceConcurrencyTest`**:
   - **Race condition test**: 10 threads attempt to debit 700 from an initial balance of 1000 simultaneously using `CountDownLatch`. Exactly 1 succeeds, 9 fail with `InsufficientBalanceException`. Final balance is 300, never negative.
   - **High-throughput load test**: **1,000 concurrent operations** (500 credits and 500 debits of 10) on a single account. Final balance equals initial balance with zero lost updates.
   - **Deadlock stress test**: **500 bidirectional transfers** concurrently between Account A and Account B ($A \to B$ and $B \to A$). Completes without deadlocks; total money conserved.
   - **Cyclic ring transfer stress test**: Ring transfers across 4 accounts ($1 \to 2 \to 3 \to 4 \to 1$). Total system balance verified invariant.
   - **Independent account test**: Verified that operations on Account A do not block operations on Account B.

4. **`BalanceControllerIntegrationTest`**:
   - Full Spring Boot integration tests with `MockMvc`.
   - Endpoint testing for account creation, balance retrieval, credit, debit, transfer.
   - HTTP status code mappings (200, 201, 400, 404, 409).

---

## 9. How to Build and Run

### Prerequisites
- **JDK 21** (Java 21)
- Maven (or use the included `./mvnw` / `mvnw.cmd` wrapper)

### Build and Run Tests
Run the entire test suite with standard Maven command:
```bash
# On Linux / macOS:
./mvnw test

# On Windows:
.\mvnw.cmd test
```

### Run Application
```bash
# On Linux / macOS:
./mvnw spring-boot:run

# On Windows:
.\mvnw.cmd spring-boot:run
```
The server will start on port `8080`.

### REST API Reference

#### 1. Create Account
```bash
curl -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{"accountId": "ACC-1", "initialBalance": 1000}'
```

#### 2. Get Balance
```bash
curl http://localhost:8080/api/v1/balance/ACC-1
```

#### 3. Credit Account
```bash
curl -X POST http://localhost:8080/api/v1/balance/credit \
  -H "Content-Type: application/json" \
  -d '{"accountId": "ACC-1", "amount": 500, "transactionId": "TX-100"}'
```

#### 4. Debit Account
```bash
curl -X POST http://localhost:8080/api/v1/balance/debit \
  -H "Content-Type: application/json" \
  -d '{"accountId": "ACC-1", "amount": 700, "transactionId": "TX-101"}'
```

#### 5. Transfer Funds
```bash
curl -X POST http://localhost:8080/api/v1/balance/transfer \
  -H "Content-Type: application/json" \
  -d '{
    "sourceAccountId": "ACC-1",
    "destinationAccountId": "ACC-2",
    "amount": 300,
    "transactionId": "TX-102"
  }'
```
