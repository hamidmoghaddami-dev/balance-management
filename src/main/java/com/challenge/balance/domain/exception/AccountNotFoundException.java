package com.challenge.balance.domain.exception;

public class AccountNotFoundException extends BalanceServiceException {
    private final String accountId;

    public AccountNotFoundException(String accountId) {
        super(String.format("Account '%s' not found", accountId));
        this.accountId = accountId;
    }

    public String getAccountId() {
        return accountId;
    }
}
