package com.challenge.balance.repository;

import com.challenge.balance.domain.model.Account;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Repository
public class InMemoryAccountRepository implements AccountRepository {

    private final ConcurrentMap<String, Account> storage = new ConcurrentHashMap<>();

    @Override
    public Optional<Account> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public Account save(Account account) {
        if (account == null) {
            throw new IllegalArgumentException("Account cannot be null");
        }
        storage.put(account.getId(), account);
        return account;
    }

    @Override
    public boolean existsById(String id) {
        return id != null && storage.containsKey(id);
    }

    @Override
    public Collection<Account> findAll() {
        return Collections.unmodifiableCollection(storage.values());
    }

    @Override
    public void deleteAll() {
        storage.clear();
    }
}
