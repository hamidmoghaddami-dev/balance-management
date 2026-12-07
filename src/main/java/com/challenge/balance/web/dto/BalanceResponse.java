package com.challenge.balance.web.dto;

public record BalanceResponse(
        String accountId,
        Long balance
) {}
