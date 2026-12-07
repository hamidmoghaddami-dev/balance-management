package com.challenge.balance.domain.exception;

public class InvalidAmountException extends BalanceServiceException {
    private final long amount;

    public InvalidAmountException(long amount) {
        super(String.format("Invalid amount: %d. Transaction amount must be strictly greater than 0", amount));
        this.amount = amount;
    }

    public long getAmount() {
        return amount;
    }
}
