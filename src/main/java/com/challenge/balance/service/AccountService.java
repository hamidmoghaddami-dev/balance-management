package com.challenge.balance.service;

import com.challenge.balance.domain.model.Account;

import java.util.Collection;

public interface AccountService {
    Account createAccount(String accountId, long initialBalance);
    Account getAccount(String accountId);
    boolean exists(String accountId);
    Collection<Account> getAllAccounts();
}
