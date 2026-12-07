package com.challenge.balance.repository;

import com.challenge.balance.domain.model.Account;

import java.util.Collection;
import java.util.Optional;

public interface AccountRepository {
    Optional<Account> findById(String id);
    Account save(Account account);
    boolean existsById(String id);
    Collection<Account> findAll();
    void deleteAll();
}
