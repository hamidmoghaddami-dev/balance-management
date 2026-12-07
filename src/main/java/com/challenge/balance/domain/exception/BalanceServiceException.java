package com.challenge.balance.domain.exception;

public abstract class BalanceServiceException extends RuntimeException {
    protected BalanceServiceException(String message) {
        super(message);
    }

    protected BalanceServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
