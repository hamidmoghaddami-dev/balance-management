package com.challenge.balance.service;

import com.challenge.balance.domain.exception.AccountAlreadyExistsException;
import com.challenge.balance.domain.exception.AccountNotFoundException;
import com.challenge.balance.domain.model.Account;
import com.challenge.balance.repository.AccountRepository;
import org.springframework.stereotype.Service;

import java.util.Collection;

@Service
public class DefaultAccountService implements AccountService {

    private final AccountRepository accountRepository;

    public DefaultAccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Override
    public Account createAccount(String accountId, long initialBalance) {
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("Account ID cannot be null or empty");
        }
        if (initialBalance < 0) {
            throw new IllegalArgumentException("Initial balance cannot be negative");
        }
        if (accountRepository.existsById(accountId)) {
            throw new AccountAlreadyExistsException(accountId);
        }
        Account account = new Account(accountId, initialBalance);
        return accountRepository.save(account);
    }

    @Override
    public Account getAccount(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("Account ID cannot be null or empty");
        }
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    @Override
    public boolean exists(String accountId) {
        return accountRepository.existsById(accountId);
    }

    @Override
    public Collection<Account> getAllAccounts() {
        return accountRepository.findAll();
    }
}
