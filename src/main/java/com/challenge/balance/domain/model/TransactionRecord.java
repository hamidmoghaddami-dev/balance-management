package com.challenge.balance.domain.model;

import com.challenge.balance.domain.exception.BalanceServiceException;
import com.challenge.balance.domain.exception.IdempotencyConflictException;

import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Tracks the execution state and parameters of a financial transaction for idempotency control.
 * Coordinates concurrent duplicate requests via CompletableFuture:
 * - The first thread initiates the operation.
 * - Any duplicate concurrent threads await the leader thread's completion future without re-executing.
 * - Conflicting parameters with the same transaction ID are rejected.
 */
public class TransactionRecord {

    private final String transactionId;
    private final TransactionType type;
    private final String sourceAccountId;
    private final String destinationAccountId;
    private final long amount;
    private final Instant createdAt;

    private final CompletableFuture<Void> completionFuture = new CompletableFuture<>();
    private volatile TransactionStatus status = TransactionStatus.PENDING;
    private volatile RuntimeException failureException;

    public TransactionRecord(
            String transactionId,
            TransactionType type,
            String sourceAccountId,
            String destinationAccountId,
            long amount
    ) {
        this.transactionId = Objects.requireNonNull(transactionId, "Transaction ID cannot be null");
        this.type = Objects.requireNonNull(type, "Transaction type cannot be null");
        this.sourceAccountId = Objects.requireNonNull(sourceAccountId, "Source account ID cannot be null");
        this.destinationAccountId = destinationAccountId;
        this.amount = amount;
        this.createdAt = Instant.now();
    }

    public String getTransactionId() {
        return transactionId;
    }

    public TransactionType getType() {
        return type;
    }

    public String getSourceAccountId() {
        return sourceAccountId;
    }

    public String getDestinationAccountId() {
        return destinationAccountId;
    }

    public long getAmount() {
        return amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public RuntimeException getFailureException() {
        return failureException;
    }

    /**
     * Verifies that an incoming duplicate request matches the exact parameters of the original transaction.
     * Throws IdempotencyConflictException if parameters diverge.
     */
    public void validateMatches(
            TransactionType expectedType,
            String expectedSourceAccountId,
            String expectedDestinationAccountId,
            long expectedAmount
    ) {
        if (this.type != expectedType) {
            throw new IdempotencyConflictException(
                    transactionId,
                    String.format("Transaction type mismatch: existing=%s, requested=%s", this.type, expectedType)
            );
        }
        if (!Objects.equals(this.sourceAccountId, expectedSourceAccountId)) {
            throw new IdempotencyConflictException(
                    transactionId,
                    String.format("Source account mismatch: existing=%s, requested=%s", this.sourceAccountId, expectedSourceAccountId)
            );
        }
        if (!Objects.equals(this.destinationAccountId, expectedDestinationAccountId)) {
            throw new IdempotencyConflictException(
                    transactionId,
                    String.format("Destination account mismatch: existing=%s, requested=%s", this.destinationAccountId, expectedDestinationAccountId)
            );
        }
        if (this.amount != expectedAmount) {
            throw new IdempotencyConflictException(
                    transactionId,
                    String.format("Amount mismatch: existing=%d, requested=%d", this.amount, expectedAmount)
            );
        }
    }

    public void markSuccess() {
        this.status = TransactionStatus.SUCCESS;
        this.completionFuture.complete(null);
    }

    public void markFailed(RuntimeException ex) {
        this.status = TransactionStatus.FAILED;
        this.failureException = ex;
        this.completionFuture.completeExceptionally(ex);
    }

    /**
     * Waits for the leader execution to finish.
     * Replays the exact outcome (success or original exception) to follower threads.
     */
    public void awaitCompletion(long timeout, TimeUnit unit) {
        try {
            this.completionFuture.get(timeout, unit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BalanceServiceException("Thread interrupted while awaiting transaction completion", e) {};
        } catch (TimeoutException e) {
            throw new BalanceServiceException(
                    String.format("Timed out waiting for concurrent transaction '%s' to complete", transactionId), e
            ) {};
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            throw new BalanceServiceException(
                    String.format("Transaction '%s' failed in original thread", transactionId), cause
            ) {};
        }
    }
}
