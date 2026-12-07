package com.challenge.balance.web;

import com.challenge.balance.repository.AccountRepository;
import com.challenge.balance.repository.IdempotencyRegistry;
import com.challenge.balance.web.dto.CreateAccountRequest;
import com.challenge.balance.web.dto.CreditRequest;
import com.challenge.balance.web.dto.DebitRequest;
import com.challenge.balance.web.dto.TransferRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("BalanceController & AccountController - REST API Integration Tests")
class BalanceControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private IdempotencyRegistry idempotencyRegistry;

    @BeforeEach
    void setUp() {
        accountRepository.deleteAll();
        idempotencyRegistry.clear();
    }

    @Test
    @DisplayName("REST: Create account returns 201 Created with initial balance")
    void testCreateAccount() throws Exception {
        CreateAccountRequest req = new CreateAccountRequest("REST-1", 1000L);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountId", is("REST-1")))
                .andExpect(jsonPath("$.balance", is(1000)));
    }

    @Test
    @DisplayName("REST: Credit returns 200 OK with updated balance")
    void testCredit() throws Exception {
        createAccountViaRest("REST-C", 500L);

        CreditRequest req = new CreditRequest("REST-C", 250L, "TX-REST-C1");

        mockMvc.perform(post("/api/v1/balance/credit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId", is("REST-C")))
                .andExpect(jsonPath("$.balance", is(750)));
    }

    @Test
    @DisplayName("REST: Debit returns 200 OK when balance is sufficient")
    void testDebit() throws Exception {
        createAccountViaRest("REST-D", 1000L);

        DebitRequest req = new DebitRequest("REST-D", 400L, "TX-REST-D1");

        mockMvc.perform(post("/api/v1/balance/debit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId", is("REST-D")))
                .andExpect(jsonPath("$.balance", is(600)));
    }

    @Test
    @DisplayName("REST: Debit returns 409 Conflict when balance is insufficient")
    void testDebitInsufficientFunds() throws Exception {
        createAccountViaRest("REST-D-LOW", 100L);

        DebitRequest req = new DebitRequest("REST-D-LOW", 500L, "TX-REST-D-FAIL");

        mockMvc.perform(post("/api/v1/balance/debit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Insufficient balance")));
    }

    @Test
    @DisplayName("REST: Transfer returns 200 OK and moves funds between accounts")
    void testTransfer() throws Exception {
        createAccountViaRest("SRC-1", 1000L);
        createAccountViaRest("DST-1", 500L);

        TransferRequest req = new TransferRequest("SRC-1", "DST-1", 300L, "TX-REST-XFER");

        mockMvc.perform(post("/api/v1/balance/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("SUCCESS")));

        // Check balances
        mockMvc.perform(get("/api/v1/balance/SRC-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance", is(700)));

        mockMvc.perform(get("/api/v1/balance/DST-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance", is(800)));
    }

    @Test
    @DisplayName("REST: Same account transfer returns 400 Bad Request")
    void testSameAccountTransferBadRequest() throws Exception {
        createAccountViaRest("SAME-ACC", 1000L);

        TransferRequest req = new TransferRequest("SAME-ACC", "SAME-ACC", 100L, "TX-SAME");

        mockMvc.perform(post("/api/v1/balance/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("source and destination accounts must be distinct")));
    }

    @Test
    @DisplayName("REST: Unknown account returns 404 Not Found")
    void testUnknownAccount() throws Exception {
        mockMvc.perform(get("/api/v1/balance/NON-EXISTENT"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", containsString("not found")));
    }

    private void createAccountViaRest(String id, long balance) throws Exception {
        CreateAccountRequest req = new CreateAccountRequest(id, balance);
        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated());
    }
}
