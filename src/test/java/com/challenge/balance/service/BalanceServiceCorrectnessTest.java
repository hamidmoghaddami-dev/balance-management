package com.challenge.balance.service;

import com.challenge.balance.domain.exception.AccountNotFoundException;
import com.challenge.balance.domain.exception.InsufficientBalanceException;
import com.challenge.balance.domain.exception.InvalidAmountException;
import com.challenge.balance.domain.exception.SameAccountTransferException;
import com.challenge.balance.domain.model.Account;
import com.challenge.balance.repository.AccountRepository;
import com.challenge.balance.repository.IdempotencyRegistry;
import com.challenge.balance.repository.InMemoryAccountRepository;
import com.challenge.balance.repository.InMemoryIdempotencyRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("BalanceService - Correctness & Business Invariant Tests")
class BalanceServiceCorrectnessTest {

    private AccountRepository accountRepository;
    private IdempotencyRegistry idempotencyRegistry;
    private BalanceService balanceService;

    @BeforeEach
    void setUp() {
        accountRepository = new InMemoryAccountRepository();
        idempotencyRegistry = new InMemoryIdempotencyRegistry();
        balanceService = new DefaultBalanceService(accountRepository, idempotencyRegistry);
    }

    @Test
    @DisplayName("Credit: increases account balance correctly")
    void testCreditSuccess() {
        accountRepository.save(new Account("ACC-1", 1000));

        balanceService.credit("ACC-1", 500, "TX-CREDIT-1");

        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1500);
    }

    @Test
    @DisplayName("Debit: decreases account balance when funds are sufficient")
    void testDebitSuccess() {
        accountRepository.save(new Account("ACC-1", 1000));

        balanceService.debit("ACC-1", 700, "TX-DEBIT-1");

        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(300);
    }

    @Test
    @DisplayName("Debit: rejects operation when balance is insufficient and leaves balance unchanged")
    void testDebitInsufficientBalance() {
        accountRepository.save(new Account("ACC-1", 1000));

        assertThatThrownBy(() -> balanceService.debit("ACC-1", 1200, "TX-DEBIT-FAIL"))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasMessageContaining("Insufficient balance");

        assertThat(balanceService.getBalance("ACC-1")).isEqualTo(1000);
    }

    @Test
    @DisplayName("Transfer: moves funds atomically between accounts")
    void testTransferSuccess() {
        accountRepository.save(new Account("ACC-A", 1000));
        accountRepository.save(new Account("ACC-B", 500));

        balanceService.transfer("ACC-A", "ACC-B", 300, "TX-XFER-1");

        assertThat(balanceService.getBalance("ACC-A")).isEqualTo(700);
        assertThat(balanceService.getBalance("ACC-B")).isEqualTo(800);
    }

    @Test
    @DisplayName("Transfer: fails if source has insufficient funds, leaving both balances unchanged")
    void testTransferInsufficientFunds() {
        accountRepository.save(new Account("ACC-A", 200));
        accountRepository.save(new Account("ACC-B", 500));

        assertThatThrownBy(() -> balanceService.transfer("ACC-A", "ACC-B", 300, "TX-XFER-FAIL"))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(balanceService.getBalance("ACC-A")).isEqualTo(200);
        assertThat(balanceService.getBalance("ACC-B")).isEqualTo(500);
    }

    @Test
    @DisplayName("Validation: rejects non-positive amounts (amount <= 0)")
    void testInvalidAmountRejected() {
        accountRepository.save(new Account("ACC-1", 1000));

        assertThatThrownBy(() -> balanceService.credit("ACC-1", 0, "TX-ZERO"))
                .isInstanceOf(InvalidAmountException.class);

        assertThatThrownBy(() -> balanceService.credit("ACC-1", -100, "TX-NEG"))
                .isInstanceOf(InvalidAmountException.class);

        assertThatThrownBy(() -> balanceService.debit("ACC-1", 0, "TX-ZERO-D"))
                .isInstanceOf(InvalidAmountException.class);

        assertThatThrownBy(() -> balanceService.debit("ACC-1", -50, "TX-NEG-D"))
                .isInstanceOf(InvalidAmountException.class);

        accountRepository.save(new Account("ACC-2", 500));
        assertThatThrownBy(() -> balanceService.transfer("ACC-1", "ACC-2", 0, "TX-ZERO-T"))
                .isInstanceOf(InvalidAmountException.class);
    }

    @Test
    @DisplayName("Validation: rejects unknown accounts with AccountNotFoundException")
    void testUnknownAccountRejected() {
        assertThatThrownBy(() -> balanceService.getBalance("UNKNOWN-ACC"))
                .isInstanceOf(AccountNotFoundException.class);

        assertThatThrownBy(() -> balanceService.credit("UNKNOWN-ACC", 100, "TX-U1"))
                .isInstanceOf(AccountNotFoundException.class);

        assertThatThrownBy(() -> balanceService.debit("UNKNOWN-ACC", 100, "TX-U2"))
                .isInstanceOf(AccountNotFoundException.class);

        accountRepository.save(new Account("ACC-EXISTING", 1000));
        assertThatThrownBy(() -> balanceService.transfer("ACC-EXISTING", "UNKNOWN-DEST", 100, "TX-U3"))
                .isInstanceOf(AccountNotFoundException.class);

        assertThatThrownBy(() -> balanceService.transfer("UNKNOWN-SRC", "ACC-EXISTING", 100, "TX-U4"))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    @DisplayName("Validation: rejects same-account transfer with SameAccountTransferException")
    void testSameAccountTransferRejected() {
        accountRepository.save(new Account("ACC-A", 1000));

        assertThatThrownBy(() -> balanceService.transfer("ACC-A", "ACC-A", 100, "TX-SELF"))
                .isInstanceOf(SameAccountTransferException.class)
                .hasMessageContaining("source and destination accounts must be distinct");

        assertThat(balanceService.getBalance("ACC-A")).isEqualTo(1000);
    }

    @Test
    @DisplayName("Validation: rejects null or blank parameters")
    void testNullOrBlankParametersRejected() {
        accountRepository.save(new Account("ACC-1", 1000));

        assertThatThrownBy(() -> balanceService.credit(null, 100, "TX-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> balanceService.credit("   ", 100, "TX-1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> balanceService.credit("ACC-1", 100, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> balanceService.credit("ACC-1", 100, "   "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
