package com.challenge.balance.service;

import com.challenge.balance.domain.exception.InsufficientBalanceException;
import com.challenge.balance.domain.model.Account;
import com.challenge.balance.repository.AccountRepository;
import com.challenge.balance.repository.IdempotencyRegistry;
import com.challenge.balance.repository.InMemoryAccountRepository;
import com.challenge.balance.repository.InMemoryIdempotencyRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BalanceService - Concurrency & Race Condition Tests")
class BalanceServiceConcurrencyTest {

    private AccountRepository accountRepository;
    private BalanceService balanceService;

    @BeforeEach
    void setUp() {
        accountRepository = new InMemoryAccountRepository();
        IdempotencyRegistry idempotencyRegistry = new InMemoryIdempotencyRegistry();
        balanceService = new DefaultBalanceService(accountRepository, idempotencyRegistry);
    }

    @Test
    @DisplayName("Race Condition & Negative Balance Prevention: 10 threads attempt to debit 700 from 1000 balance")
    void testConcurrentDebitsPreventNegativeBalance() throws Exception {
        accountRepository.save(new Account("ACC-1", 1000));

        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(threadCount);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger failureCount = new AtomicInteger();

        for (int i = 0; i < threadCount; i++) {
            final String txId = "TX-RACE-DEBIT-" + i;
            executor.submit(() -> {
                try {
                    startGate.await(); // Simultaneous release of all worker threads
                    balanceService.debit("ACC-1", 700, txId);
                    successCount.incrementAndGet();
                } catch (InsufficientBalanceException e) {
                    failureCount.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        startGate.countDown(); // Unleash all threads simultaneously
        assertThat(endGate.await(5, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // Invariant: Exactly 1 thread must succeed, and 9 must fail with InsufficientBalanceException
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(failureCount.get()).isEqualTo(9);

        // Final balance must be 300 and NEVER negative
        long finalBalance = balanceService.getBalance("ACC-1");
        assertThat(finalBalance).isEqualTo(300);
        assertThat(finalBalance).isNotNegative();
    }

    @Test
    @DisplayName("High-Throughput Concurrency: 1,000 concurrent operations on a single account without lost updates")
    void testHighThroughputSingleAccount1000Operations() throws Exception {
        long initialBalance = 100_000L;
        accountRepository.save(new Account("ACC-HIGH-LOAD", initialBalance));

        int operationsCount = 1000;
        int credits = 500;
        int debits = 500;
        long amountPerOp = 10L;

        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(operationsCount);

        for (int i = 0; i < credits; i++) {
            final String txId = "TX-CREDIT-STRESS-" + i;
            executor.submit(() -> {
                try {
                    startGate.await();
                    balanceService.credit("ACC-HIGH-LOAD", amountPerOp, txId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        for (int i = 0; i < debits; i++) {
            final String txId = "TX-DEBIT-STRESS-" + i;
            executor.submit(() -> {
                try {
                    startGate.await();
                    balanceService.debit("ACC-HIGH-LOAD", amountPerOp, txId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        startGate.countDown(); // Release all 1000 tasks
        assertThat(endGate.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // Invariant: 500 * 10 credited, 500 * 10 debited => final balance equals initial balance exactly
        assertThat(balanceService.getBalance("ACC-HIGH-LOAD")).isEqualTo(initialBalance);
    }

    @Test
    @DisplayName("Deadlock Prevention: 500 bidirectional transfers between Account A and Account B concurrently")
    void testDeadlockFreeBidirectionalTransfers() throws Exception {
        accountRepository.save(new Account("ACC-A", 10_000));
        accountRepository.save(new Account("ACC-B", 10_000));

        int pairs = 250;
        int totalThreads = pairs * 2; // 500 total transfers
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(totalThreads);

        // Group 1: transfer A -> B
        for (int i = 0; i < pairs; i++) {
            final String txId = "TX-A-TO-B-" + i;
            executor.submit(() -> {
                try {
                    startGate.await();
                    balanceService.transfer("ACC-A", "ACC-B", 10, txId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        // Group 2: transfer B -> A (reverse direction)
        for (int i = 0; i < pairs; i++) {
            final String txId = "TX-B-TO-A-" + i;
            executor.submit(() -> {
                try {
                    startGate.await();
                    balanceService.transfer("ACC-B", "ACC-A", 10, txId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    endGate.countDown();
                }
            });
        }

        startGate.countDown(); // Unleash bidirectional transfers simultaneously
        assertThat(endGate.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // Invariant: Total money in system must remain 20,000
        long balA = balanceService.getBalance("ACC-A");
        long balB = balanceService.getBalance("ACC-B");
        assertThat(balA + balB).isEqualTo(20_000);
        assertThat(balA).isEqualTo(10_000);
        assertThat(balB).isEqualTo(10_000);
    }

    @Test
    @DisplayName("Cyclic Deadlock Freedom: Ring transfers among multiple accounts (A->B, B->C, C->D, D->A)")
    void testMultiAccountRingTransfersDeadlockFreedom() throws Exception {
        accountRepository.save(new Account("ACC-1", 5_000));
        accountRepository.save(new Account("ACC-2", 5_000));
        accountRepository.save(new Account("ACC-3", 5_000));
        accountRepository.save(new Account("ACC-4", 5_000));

        int opsPerEdge = 100;
        int totalOps = opsPerEdge * 4;
        ExecutorService executor = Executors.newFixedThreadPool(32);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch endGate = new CountDownLatch(totalOps);

        for (int i = 0; i < opsPerEdge; i++) {
            final String tx1 = "TX-RING-12-" + i;
            final String tx2 = "TX-RING-23-" + i;
            final String tx3 = "TX-RING-34-" + i;
            final String tx4 = "TX-RING-41-" + i;

            executor.submit(() -> {
                try { startGate.await(); balanceService.transfer("ACC-1", "ACC-2", 5, tx1); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                finally { endGate.countDown(); }
            });
            executor.submit(() -> {
                try { startGate.await(); balanceService.transfer("ACC-2", "ACC-3", 5, tx2); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                finally { endGate.countDown(); }
            });
            executor.submit(() -> {
                try { startGate.await(); balanceService.transfer("ACC-3", "ACC-4", 5, tx3); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                finally { endGate.countDown(); }
            });
            executor.submit(() -> {
                try { startGate.await(); balanceService.transfer("ACC-4", "ACC-1", 5, tx4); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                finally { endGate.countDown(); }
            });
        }

        startGate.countDown();
        assertThat(endGate.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        long b1 = balanceService.getBalance("ACC-1");
        long b2 = balanceService.getBalance("ACC-2");
        long b3 = balanceService.getBalance("ACC-3");
        long b4 = balanceService.getBalance("ACC-4");

        // Invariant: Total sum must remain exactly 20,000
        assertThat(b1 + b2 + b3 + b4).isEqualTo(20_000);
        assertThat(b1).isEqualTo(5_000);
        assertThat(b2).isEqualTo(5_000);
        assertThat(b3).isEqualTo(5_000);
        assertThat(b4).isEqualTo(5_000);
    }

    @Test
    @DisplayName("Independent Accounts: Operations on Account A do not block operations on Account B")
    void testIndependentAccountsDoNotBlock() throws Exception {
        accountRepository.save(new Account("ACC-A", 1000));
        accountRepository.save(new Account("ACC-B", 1000));

        CountDownLatch threadAStarted = new CountDownLatch(1);
        CountDownLatch releaseThreadA = new CountDownLatch(1);
        CountDownLatch threadBCompleted = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        // Thread 1 locks Account A and holds the lock temporarily
        executor.submit(() -> {
            Account accA = accountRepository.findById("ACC-A").orElseThrow();
            accA.getRwLock().writeLock().lock();
            try {
                threadAStarted.countDown();
                releaseThreadA.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                accA.getRwLock().writeLock().unlock();
            }
        });

        // Thread 2 operates on Account B
        executor.submit(() -> {
            try {
                threadAStarted.await(5, TimeUnit.SECONDS);
                balanceService.credit("ACC-B", 500, "TX-INDEP-B");
                threadBCompleted.countDown();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        // Thread B should complete immediately without being blocked by Account A's held lock
        boolean finishedInTime = threadBCompleted.await(1, TimeUnit.SECONDS);
        releaseThreadA.countDown();

        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        assertThat(finishedInTime)
                .as("Operation on Account B should not be blocked while Account A is locked")
                .isTrue();
        assertThat(balanceService.getBalance("ACC-B")).isEqualTo(1500);
    }
}
