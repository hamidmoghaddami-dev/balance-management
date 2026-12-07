package com.challenge.balance.domain.model;

import com.challenge.balance.domain.exception.InsufficientBalanceException;
import com.challenge.balance.domain.exception.InvalidAmountException;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Represents a financial account in the domain.
 * State mutations are guarded by a fair ReentrantReadWriteLock to provide:
 * 1. Mutual exclusion during balance mutations (credit, debit, transfer).
 * 2. High concurrency for concurrent balance reads.
 * 3. FIFO fairness under high thread contention to prevent thread starvation.
 */
public class Account {

    private final String id;
    private long balance;
    private final ReentrantReadWriteLock rwLock;

    public Account(String id, long initialBalance) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Account ID cannot be null or empty");
        }
        if (initialBalance < 0) {
            throw new IllegalArgumentException(
                    String.format("Initial balance cannot be negative: %d", initialBalance)
            );
        }
        this.id = id;
        this.balance = initialBalance;
        // Fair lock ensures FIFO fairness for waiting threads under high concurrency
        this.rwLock = new ReentrantReadWriteLock(true);
    }

    public String getId() {
        return id;
    }

    public ReentrantReadWriteLock getRwLock() {
        return rwLock;
    }

    /**
     * Reads the current balance.
     * Note: Callers should acquire the read lock or write lock to ensure linearizable visibility.
     */
    public long getBalance() {
        return balance;
    }

    /**
     * Credits the account balance.
     * Defensive invariant: caller MUST hold the write lock.
     * Uses Math.addExact to prevent silent arithmetic overflow.
     */
    public void credit(long amount) {
        assertWriteLockHeld();
        if (amount <= 0) {
            throw new InvalidAmountException(amount);
        }
        this.balance = Math.addExact(this.balance, amount);
    }

    /**
     * Debits the account balance if funds are sufficient.
     * Defensive invariant: caller MUST hold the write lock.
     */
    public void debit(long amount) {
        assertWriteLockHeld();
        if (amount <= 0) {
            throw new InvalidAmountException(amount);
        }
        if (this.balance < amount) {
            throw new InsufficientBalanceException(this.id, this.balance, amount);
        }
        this.balance -= amount;
    }

    private void assertWriteLockHeld() {
        if (!rwLock.isWriteLockedByCurrentThread()) {
            throw new IllegalStateException(
                    String.format("Write lock must be held by current thread to mutate balance on account '%s'", id)
            );
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Account account = (Account) o;
        return Objects.equals(id, account.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Account{" +
                "id='" + id + '\'' +
                ", balance=" + balance +
                '}';
    }
}
