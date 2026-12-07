package com.challenge.balance.domain.exception;

public class SameAccountTransferException extends BalanceServiceException {
    private final String accountId;

    public SameAccountTransferException(String accountId) {
        super(String.format("Invalid transfer: source and destination accounts must be distinct (both given as '%s')", accountId));
        this.accountId = accountId;
    }

    public String getAccountId() {
        return accountId;
    }
}
