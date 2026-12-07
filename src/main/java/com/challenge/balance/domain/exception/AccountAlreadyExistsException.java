package com.challenge.balance.domain.exception;

public class AccountAlreadyExistsException extends BalanceServiceException {
    private final String accountId;

    public AccountAlreadyExistsException(String accountId) {
        super(String.format("Account '%s' already exists", accountId));
        this.accountId = accountId;
    }

    public String getAccountId() {
        return accountId;
    }
}
