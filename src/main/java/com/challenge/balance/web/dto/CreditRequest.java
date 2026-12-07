package com.challenge.balance.web.dto;


import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public class CreditRequest {

    @NotBlank(message = "Account ID cannot be blank")
    private String accountId;

    @Positive(message = "Amount must be strictly positive")
    private long amount;

    @NotBlank(message = "Transaction ID cannot be blank")
    private String transactionId;

    public CreditRequest() {
    }

    public CreditRequest(String accountId, long amount, String transactionId) {
        this.accountId = accountId;
        this.amount = amount;
        this.transactionId = transactionId;
    }

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public long getAmount() {
        return amount;
    }

    public void setAmount(long amount) {
        this.amount = amount;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }
}
