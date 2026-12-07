package com.challenge.balance.web;

import com.challenge.balance.domain.model.Account;
import com.challenge.balance.service.AccountService;
import com.challenge.balance.web.dto.AccountResponse;
import com.challenge.balance.web.dto.CreateAccountRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        Account account = accountService.createAccount(request.getAccountId(), request.getInitialBalance());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AccountResponse(account.getId(), account.getBalance()));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable String accountId) {
        Account account = accountService.getAccount(accountId);
        return ResponseEntity.ok(new AccountResponse(account.getId(), account.getBalance()));
    }

    @GetMapping
    public ResponseEntity<Collection<AccountResponse>> getAllAccounts() {
        Collection<AccountResponse> accounts = accountService.getAllAccounts().stream()
                .map(a -> new AccountResponse(a.getId(), a.getBalance()))
                .collect(Collectors.toList());
        return ResponseEntity.ok(accounts);
    }
}
