package com.challenge.balance.web;

import com.challenge.balance.service.BalanceService;
import com.challenge.balance.web.dto.BalanceResponse;
import com.challenge.balance.web.dto.CreditRequest;
import com.challenge.balance.web.dto.DebitRequest;
import com.challenge.balance.web.dto.TransferRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/balance")
public class BalanceController {

    private final BalanceService balanceService;

    public BalanceController(BalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @PostMapping("/credit")
    public ResponseEntity<BalanceResponse> credit(@Valid @RequestBody CreditRequest request) {
        balanceService.credit(request.getAccountId(), request.getAmount(), request.getTransactionId());
        long newBalance = balanceService.getBalance(request.getAccountId());
        return ResponseEntity.ok(new BalanceResponse(request.getAccountId(), newBalance));
    }

    @PostMapping("/debit")
    public ResponseEntity<BalanceResponse> debit(@Valid @RequestBody DebitRequest request) {
        balanceService.debit(request.getAccountId(), request.getAmount(), request.getTransactionId());
        long newBalance = balanceService.getBalance(request.getAccountId());
        return ResponseEntity.ok(new BalanceResponse(request.getAccountId(), newBalance));
    }

    @PostMapping("/transfer")
    public ResponseEntity<Map<String, Object>> transfer(@Valid @RequestBody TransferRequest request) {
        balanceService.transfer(
                request.getSourceAccountId(),
                request.getDestinationAccountId(),
                request.getAmount(),
                request.getTransactionId()
        );
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "sourceAccountId", request.getSourceAccountId(),
                "destinationAccountId", request.getDestinationAccountId(),
                "amount", request.getAmount(),
                "transactionId", request.getTransactionId()
        ));
    }

    @GetMapping("/{accountId}")
    public ResponseEntity<BalanceResponse> getBalance(@PathVariable String accountId) {
        long balance = balanceService.getBalance(accountId);
        return ResponseEntity.ok(new BalanceResponse(accountId, balance));
    }
}
