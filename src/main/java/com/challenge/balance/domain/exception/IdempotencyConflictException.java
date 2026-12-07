package com.challenge.balance.domain.exception;

public class IdempotencyConflictException extends BalanceServiceException {

    private final String transactionId;

    public IdempotencyConflictException(String transactionId, String details) {
        super(String.format("Idempotency conflict for transaction '%s': %s", transactionId, details));
        this.transactionId = transactionId;
    }

    public String getTransactionId() {
        return transactionId;
    }
}
