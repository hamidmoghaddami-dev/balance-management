package com.challenge.balance.service;

/**
 * Service interface required by the Coding Challenge specification.
 */
public interface BalanceService {

    /**
     * Credits the specified amount to the account.
     * Idempotent based on transactionId.
     *
     * @param accountId     target account ID
     * @param amount        amount to credit (must be strictly > 0)
     * @param transactionId unique transaction ID
     */
    void credit(
            String accountId,
            long amount,
            String transactionId
    );

    /**
     * Debits the specified amount from the account if balance is sufficient.
     * Idempotent based on transactionId.
     *
     * @param accountId     target account ID
     * @param amount        amount to debit (must be strictly > 0)
     * @param transactionId unique transaction ID
     */
    void debit(
            String accountId,
            long amount,
            String transactionId
    );

    /**
     * Transfers the specified amount from source to destination account atomically.
     * Deadlock-free and idempotent based on transactionId.
     *
     * @param sourceAccountId      source account ID
     * @param destinationAccountId destination account ID
     * @param amount               amount to transfer (must be strictly > 0)
     * @param transactionId        unique transaction ID
     */
    void transfer(
            String sourceAccountId,
            String destinationAccountId,
            long amount,
            String transactionId
    );

    /**
     * Retrieves current balance of an account.
     * Linearizable read ensuring no dirty or intermediate states are observed.
     *
     * @param accountId target account ID
     * @return current balance
     */
    long getBalance(String accountId);
}
