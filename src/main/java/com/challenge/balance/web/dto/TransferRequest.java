package com.challenge.balance.web.dto;


import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public class TransferRequest {

    @NotBlank(message = "Source account ID cannot be blank")
    private String sourceAccountId;

    @NotBlank(message = "Destination account ID cannot be blank")
    private String destinationAccountId;

    @Positive(message = "Amount must be strictly positive")
    private long amount;

    @NotBlank(message = "Transaction ID cannot be blank")
    private String transactionId;

    public TransferRequest() {
    }

    public TransferRequest(String sourceAccountId, String destinationAccountId, long amount, String transactionId) {
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.amount = amount;
        this.transactionId = transactionId;
    }

    public String getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(String sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public String getDestinationAccountId() {
        return destinationAccountId;
    }

    public void setDestinationAccountId(String destinationAccountId) {
        this.destinationAccountId = destinationAccountId;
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
