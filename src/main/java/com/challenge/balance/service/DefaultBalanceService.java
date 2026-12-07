package com.challenge.balance.service;

import com.challenge.balance.domain.exception.AccountNotFoundException;
import com.challenge.balance.domain.exception.InvalidAmountException;
import com.challenge.balance.domain.exception.SameAccountTransferException;
import com.challenge.balance.domain.model.Account;
import com.challenge.balance.domain.model.TransactionRecord;
import com.challenge.balance.domain.model.TransactionType;
import com.challenge.balance.repository.AccountRepository;
import com.challenge.balance.repository.IdempotencyRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/**
 * Production-ready implementation of BalanceService fulfilling all coding challenge requirements:
 * 1. Concurrency: fine-grained per-account ReentrantReadWriteLock ensures maximum parallelism.
 * 2. Deadlock-freedom: canonical lock ordering based on lexicographical account ID comparison.
 * 3. Idempotency: atomic registration of transaction records with CompletableFuture-based coordination
 *    for concurrent duplicates and parameter validation to detect idempotency conflicts.
 * 4. Transfer Atomicity: both source and destination accounts are locked atomically across debit and credit.
 * 5. Linearizable reads: getBalance acquires read lock to prevent observing partial transfer states.
 */
@Service
public class DefaultBalanceService implements BalanceService {

    private static final Logger log = LoggerFactory.getLogger(DefaultBalanceService.class);
    private static final long TRANSACTION_WAIT_TIMEOUT_SECONDS = 30;

    private final AccountRepository accountRepository;
    private final IdempotencyRegistry idempotencyRegistry;

    public DefaultBalanceService(AccountRepository accountRepository, IdempotencyRegistry idempotencyRegistry) {
        this.accountRepository = accountRepository;
        this.idempotencyRegistry = idempotencyRegistry;
    }

    @Override
    public void credit(String accountId, long amount, String transactionId) {
        validateAccountId(accountId);
        validateAmount(amount);
        validateTransactionId(transactionId);

        executeIdempotent(TransactionType.CREDIT, accountId, null, amount, transactionId, () -> {
            Account account = getExistingAccount(accountId);
            account.getRwLock().writeLock().lock();
            try {
                account.credit(amount);
                log.debug("Credited {} to account '{}'. New balance: {}", amount, accountId, account.getBalance());
            } finally {
                account.getRwLock().writeLock().unlock();
            }
        });
    }

    @Override
    public void debit(String accountId, long amount, String transactionId) {
        validateAccountId(accountId);
        validateAmount(amount);
        validateTransactionId(transactionId);

        executeIdempotent(TransactionType.DEBIT, accountId, null, amount, transactionId, () -> {
            Account account = getExistingAccount(accountId);
            account.getRwLock().writeLock().lock();
            try {
                account.debit(amount);
                log.debug("Debited {} from account '{}'. New balance: {}", amount, accountId, account.getBalance());
            } finally {
                account.getRwLock().writeLock().unlock();
            }
        });
    }

    @Override
    public void transfer(String sourceAccountId, String destinationAccountId, long amount, String transactionId) {
        validateAccountId(sourceAccountId);
        validateAccountId(destinationAccountId);
        validateAmount(amount);
        validateTransactionId(transactionId);

        if (sourceAccountId.equals(destinationAccountId)) {
            throw new SameAccountTransferException(sourceAccountId);
        }

        executeIdempotent(TransactionType.TRANSFER, sourceAccountId, destinationAccountId, amount, transactionId, () -> {
            Account source = getExistingAccount(sourceAccountId);
            Account destination = getExistingAccount(destinationAccountId);

            // Canonical lock ordering: sort by accountId to strictly prevent deadlocks
            Account firstLockAccount;
            Account secondLockAccount;

            if (sourceAccountId.compareTo(destinationAccountId) < 0) {
                firstLockAccount = source;
                secondLockAccount = destination;
            } else {
                firstLockAccount = destination;
                secondLockAccount = source;
            }

            firstLockAccount.getRwLock().writeLock().lock();
            try {
                secondLockAccount.getRwLock().writeLock().lock();
                try {
                    // Atomic execution of debit from source and credit to destination
                    source.debit(amount);
                    destination.credit(amount);
                    log.debug("Transferred {} from '{}' to '{}'. Tx: {}", amount, sourceAccountId, destinationAccountId, transactionId);
                } finally {
                    secondLockAccount.getRwLock().writeLock().unlock();
                }
            } finally {
                firstLockAccount.getRwLock().writeLock().unlock();
            }
        });
    }

    @Override
    public long getBalance(String accountId) {
        validateAccountId(accountId);
        Account account = getExistingAccount(accountId);

        account.getRwLock().readLock().lock();
        try {
            return account.getBalance();
        } finally {
            account.getRwLock().readLock().unlock();
        }
    }

    private void executeIdempotent(
            TransactionType type,
            String sourceAccountId,
            String destinationAccountId,
            long amount,
            String transactionId,
            Runnable operation
    ) {
        TransactionRecord candidate = new TransactionRecord(
                transactionId,
                type,
                sourceAccountId,
                destinationAccountId,
                amount
        );

        TransactionRecord existing = idempotencyRegistry.registerIfAbsent(candidate);

        if (existing == null) {
            // Leader thread: execute business operation and complete future
            try {
                operation.run();
                candidate.markSuccess();
            } catch (RuntimeException ex) {
                candidate.markFailed(ex);
                throw ex;
            }
        } else {
            // Duplicate request (concurrent or subsequent retry):
            // 1. Verify idempotency parameters match
            existing.validateMatches(type, sourceAccountId, destinationAccountId, amount);

            // 2. Await leader outcome and mirror result
            existing.awaitCompletion(TRANSACTION_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    private Account getExistingAccount(String accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new AccountNotFoundException(accountId));
    }

    private void validateAccountId(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new IllegalArgumentException("Account ID cannot be null or empty");
        }
    }

    private void validateAmount(long amount) {
        if (amount <= 0) {
            throw new InvalidAmountException(amount);
        }
    }

    private void validateTransactionId(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            throw new IllegalArgumentException("Transaction ID cannot be null or empty");
        }
    }
}
