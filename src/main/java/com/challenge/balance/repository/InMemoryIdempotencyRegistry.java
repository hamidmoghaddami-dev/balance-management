package com.challenge.balance.repository;

import com.challenge.balance.domain.model.TransactionRecord;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
public class InMemoryIdempotencyRegistry implements IdempotencyRegistry {

    private final ConcurrentMap<String, TransactionRecord> registry = new ConcurrentHashMap<>();

    @Override
    public Optional<TransactionRecord> findById(String transactionId) {
        if (transactionId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(registry.get(transactionId));
    }

    @Override
    public TransactionRecord registerIfAbsent(TransactionRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("TransactionRecord cannot be null");
        }
        return registry.putIfAbsent(record.getTransactionId(), record);
    }

    @Override
    public void clear() {
        registry.clear();
    }
}
