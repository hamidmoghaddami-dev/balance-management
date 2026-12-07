package com.challenge.balance.web.dto;


import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public class CreateAccountRequest {

    @NotBlank(message = "Account ID cannot be blank")
    private String accountId;

    @Min(value = 0, message = "Initial balance cannot be negative")
    private long initialBalance;

    public CreateAccountRequest() {
    }

    public CreateAccountRequest(String accountId, long initialBalance) {
        this.accountId = accountId;
        this.initialBalance = initialBalance;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public long getInitialBalance() {
        return initialBalance;
    }

    public void setInitialBalance(long initialBalance) {
        this.initialBalance = initialBalance;
    }
}
