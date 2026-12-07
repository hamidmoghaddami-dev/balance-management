package com.challenge.balance.service;

import com.challenge.balance.domain.exception.IdempotencyConflictException;
import com.challenge.balance.domain.exception.InsufficientBalanceException;
import com.challenge.balance.domain.model.Account;
import com.challenge.balance.repository.AccountRepository;
import com.challenge.balance.repository.IdempotencyRegistry;
import com.challenge.balance.repository.InMemoryAccountRepository;
import com.challenge.balance.repository.InMemoryIdempotencyRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("BalanceService - Idempotency Tests")
class BalanceServiceIdempotencyTest {

    private AccountRepository accountRepository;
    private BalanceService balanceService;

    @BeforeEach
    void setUp() {
        accountRepository = new InMemoryAccountRepository();
        IdempotencyRegistry idempotencyRegistry = new InMemoryIdempotencyRegistry();
        balanceService = new DefaultBalanceService(accountRepository, idempotencyRegistry);
    }

    @Test
    @DisplayName("Idempotency: Sequential duplicate credits with identical transactionId are applied only once")
    void testSequentialDuplicateCredits() {
        accountRepository.save(new Account("ACC-1", 1000));

        balanceService.credit("ACC-1", 100, "TX-CREDIT-IDEM");
        balanceService.credit("ACC-1", 100, "TX-CREDIT-IDEM");
        balanceService.credit("ACC-1", 100, "TX-CREDIT-IDEM");

        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1100);
    }

    @Test
    @DisplayName("Idempotency: Sequential duplicate debits with identical transactionId are applied only once")
    void testSequentialDuplicateDebits() {
        accountRepository.save(new Account("ACC-1", 1000));

        balanceService.debit("ACC-1", 300, "TX-DEBIT-IDEM");
        balanceService.debit("ACC-1", 300, "TX-DEBIT-IDEM");
        balanceService.debit("ACC-1", 300, "TX-DEBIT-IDEM");

        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(700);
    }

    @Test
    @DisplayName("Idempotency: Sequential duplicate transfers with identical transactionId are applied only once")
    void testSequentialDuplicateTransfers() {
        accountRepository.save(new Account("ACC-A", 1000));
        accountRepository.save(new Account("ACC-B", 500));

        balanceService.transfer("ACC-A", "ACC-B", 200, "TX-XFER-IDEM");
        balanceService.transfer("ACC-A", "ACC-B", 200, "TX-XFER-IDEM");
        balanceService.transfer("ACC-A", "ACC-B", 200, "TX-XFER-IDEM");

        assertThat(balanceService.getBalance("ACC-A")).isEqualTo(800);
        assertThat(balanceService.getBalance("ACC-B")).isEqualTo(700);
    }

    @Test
    @DisplayName("Idempotency: Re-submitting a failed transaction replays the exact failure without re-executing")
    void testFailedTransactionRetry() {
        accountRepository.save(new Account("ACC-1", 100));

        // First attempt fails due to insufficient balance
        assertThatThrownBy(() -> balanceService.debit("ACC-1", 500, "TX-FAIL-RETRY"))
                .isInstanceOf(InsufficientBalanceException.class);

        // Deposit funds directly into repository (simulating money arriving later)
        Account acc = accountRepository.findById("ACC-1").orElseThrow();
        acc.getRwLock().writeLock().lock();
        try {
            acc.credit(1000);
        } finally {
            acc.getRwLock().writeLock().unlock();
        }

        // Retrying the failed transaction ID must replay the recorded failure
        assertThatThrownBy(() -> balanceService.debit("ACC-1", 500, "TX-FAIL-RETRY"))
                .isInstanceOf(InsufficientBalanceException.class);

        // Account balance remains 1100 (500 was NOT debited by the failed transaction retry)
        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1100);
    }

    @Test
    @DisplayName("Idempotency: Reusing a transactionId with conflicting parameters throws IdempotencyConflictException")
    void testConflictingParametersRejected() {
        accountRepository.save(new Account("ACC-1", 1000));
        accountRepository.save(new Account("ACC-2", 1000));

        balanceService.credit("ACC-1", 100, "TX-SHARED");

        // Conflict 1: Different amount
        assertThatThrownBy(() -> balanceService.credit("ACC-1", 200, "TX-SHARED"))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("Amount mismatch");

        // Conflict 2: Different account
        assertThatThrownBy(() -> balanceService.credit("ACC-2", 100, "TX-SHARED"))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("Source account mismatch");

        // Conflict 3: Different operation type (Debit instead of Credit)
        assertThatThrownBy(() -> balanceService.debit("ACC-1", 100, "TX-SHARED"))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("Transaction type mismatch");

        // Verify balance is only affected by the original valid transaction
        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1100);
        assertThat(balanceService.getBalance("ACC-2")).isEqualTo(1000);
    }

    @Test
    @DisplayName("Idempotency Under High Concurrency: 50 concurrent threads submit the exact same credit transaction")
    void testConcurrentDuplicateCredits() throws Exception {
        accountRepository.save(new Account("ACC-1", 1000));

        int threadCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CyclicBarrier barrier = new CyclicBarrier(threadCount);
        List<Callable<Void>> tasks = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                barrier.await(); // Synchronize all threads to fire simultaneously
                balanceService.credit("ACC-1", 250, "TX-CONCURRENT-CREDIT");
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        for (Future<Void> future : futures) {
            future.get(); // Ensure no exception was thrown by any thread
        }

        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        // Exactly one increment should have been applied
        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1250);
    }

    @Test
    @DisplayName("Idempotency Under High Concurrency: 50 concurrent threads submit the exact same transfer transaction")
    void testConcurrentDuplicateTransfers() throws Exception {
        accountRepository.save(new Account("ACC-A", 1000));
        accountRepository.save(new Account("ACC-B", 500));

        int threadCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CyclicBarrier barrier = new CyclicBarrier(threadCount);
        List<Callable<Void>> tasks = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                barrier.await();
                balanceService.transfer("ACC-A", "ACC-B", 300, "TX-CONCURRENT-TRANSFER");
                return null;
            });
        }

        List<Future<Void>> futures = executor.invokeAll(tasks);
        for (Future<Void> future : futures) {
            future.get();
        }

        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        // Transfer applied exactly once
        assertThat(balanceService.getBalance("ACC-A")).isEqualTo(700);
        assertThat(balanceService.getBalance("ACC-B")).isEqualTo(800);
    }
}
