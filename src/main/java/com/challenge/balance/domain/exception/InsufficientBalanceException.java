package com.challenge.balance.domain.exception;

public class InsufficientBalanceException extends BalanceServiceException {
    private final String accountId;
    private final long currentBalance;
    private final long requestedAmount;

    public InsufficientBalanceException(String accountId, long currentBalance, long requestedAmount) {
        super(String.format("Insufficient balance for account '%s': current balance is %d, requested amount is %d",
                accountId, currentBalance, requestedAmount));
        this.accountId = accountId;
        this.currentBalance = currentBalance;
        this.requestedAmount = requestedAmount;
    }

    public String getAccountId() {
        return accountId;
    }

    public long getCurrentBalance() {
        return currentBalance;
    }

    public long getRequestedAmount() {
        return requestedAmount;
    }
}
