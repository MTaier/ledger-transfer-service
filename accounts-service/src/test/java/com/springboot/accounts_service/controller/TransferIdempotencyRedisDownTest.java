package com.springboot.accounts_service.controller;

import com.jayway.jsonpath.JsonPath;
import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.support.TestDataFactory;
import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.transfer.dto.DepositEntry;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import com.springboot.accounts_service.repository.TransferRepository;
import com.springboot.accounts_service.service.TransferService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.UUID;

import static com.springboot.accounts_service.support.AuthTestSupport.asOwnerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// O StringRedisTemplate e trocado por um mock que sempre falha,
// simulando o Redis fora do ar. O banco continua de verdade.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
class TransferIdempotencyRedisDownTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransferService transferService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TestDataFactory testData;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @MockitoBean
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void redisIsDown() {
        when(stringRedisTemplate.opsForValue())
                .thenThrow(new RedisConnectionFailureException("Simulated Redis outage"));
    }

    @AfterEach
    void cleanUp() {
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        testData.deleteCustomerAccountsAndUsers();
    }

    @Test
    @DisplayName("With Redis down, a repeated Idempotency-Key still returns the original transfer and never duplicates it")
    void shouldStayIdempotentWhenRedisIsDown() throws Exception {
        var source = testData.createAccount("John Doe", "88461276094");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        transferService.createDeposit(source.getUserId(), source.getId(), new DepositEntry(new BigDecimal("100.00")));
        var key = UUID.randomUUID();

        var first = postTransfer(key, source, destination.getId(), "50.00");
        var second = postTransfer(key, source, destination.getId(), "50.00");

        assertThat(readId(second)).as("same transfer returned").isEqualTo(readId(first));

        // Deposito + uma transferencia.
        assertThat(transferRepository.count()).as("transfers in the database").isEqualTo(2);
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(source.getId()))
                .as("source balance").isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("With Redis down, a repeated Idempotency-Key with a different body still returns 422")
    void shouldStillRejectDifferentBodyWhenRedisIsDown() throws Exception {
        var source = testData.createAccount("John Doe", "88461276094");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        transferService.createDeposit(source.getUserId(), source.getId(), new DepositEntry(new BigDecimal("100.00")));
        var key = UUID.randomUUID();

        postTransfer(key, source, destination.getId(), "50.00");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", key.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 70.00}
                            """.formatted(source.getId(), destination.getId())))
                .andExpect(status().isUnprocessableContent());

        assertThat(transferRepository.count()).as("transfers in the database").isEqualTo(2);
    }

    private MvcResult postTransfer(UUID key, Account from, Long to, String amount) throws Exception {
        return mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(from))
                        .header("Idempotency-Key", key.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": %s}
                            """.formatted(from.getId(), to, amount)))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private static Long readId(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }
}
