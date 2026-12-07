package com.challenge.balance.repository;

import com.challenge.balance.domain.model.TransactionRecord;

import java.util.Optional;

public interface IdempotencyRegistry {
    Optional<TransactionRecord> findById(String transactionId);

    /**
     * Atomically registers the record if no record exists for the given transaction ID.
     *
     * @param record the candidate transaction record
     * @return null if this was the first registration, or the existing record if already present
     */
    TransactionRecord registerIfAbsent(TransactionRecord record);

    void clear();
}
