package com.springboot.accounts_service.controller;

import com.jayway.jsonpath.JsonPath;
import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.support.TestDataFactory;
import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.transfer.Transfer;
import com.springboot.accounts_service.model.transfer.dto.DepositEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import com.springboot.accounts_service.repository.TransferRepository;
import com.springboot.accounts_service.service.IdempotencyService;
import com.springboot.accounts_service.service.TransferService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.springboot.accounts_service.support.AuthTestSupport.asOwnerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Sem @Transactional: cada requisicao precisa gravar de verdade no banco,
// como em producao, para a repeticao encontrar a transferencia anterior.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
class TransferIdempotencyTest {

    private static final int PARALLEL_REQUESTS = 20;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private IdempotencyService idempotencyService;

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

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @AfterEach
    void cleanUp() {
        ledgerEntryRepository.deleteAll();
        transferRepository.deleteAll();
        testData.deleteCustomerAccountsAndUsers();
    }

    @Test
    @DisplayName("New Idempotency-Key: creates the transfer, stores the key in the database and caches it in Redis")
    void shouldCreateTransferForNewKey() throws Exception {
        var source = createAccountWithBalance("John Doe", "88461276094", "100.00");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        var key = UUID.randomUUID();

        var result = postTransfer(key, source, destination.getId(), "50.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn();

        var id = readId(result.getResponse().getContentAsString());

        var saved = transferRepository.findByIdempotencyKey(key);
        assertThat(saved).as("transfer saved with the key").isPresent();
        assertThat(saved.get().getId()).isEqualTo(id);
        assertThat(saved.get().getRequestHash()).as("request hash").hasSize(64);

        var cached = stringRedisTemplate.opsForValue().get("transfer:idempotency:" + key);
        assertThat(cached).as("value cached in Redis").isEqualTo(saved.get().getRequestHash() + "|" + id);

        var ttl = stringRedisTemplate.getExpire("transfer:idempotency:" + key, TimeUnit.SECONDS);
        assertThat(ttl).as("Redis TTL in seconds").isBetween(23L * 3600, 24L * 3600);
    }

    @Test
    @DisplayName("Same Idempotency-Key and same body: returns the original transfer and moves the money only once")
    void shouldReturnOriginalTransferWhenRepeatedWithSameBody() throws Exception {
        var source = createAccountWithBalance("John Doe", "88461276094", "100.00");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        var key = UUID.randomUUID();

        var first = postTransfer(key, source, destination.getId(), "50.00")
                .andExpect(status().isCreated())
                .andReturn();

        // Mesmo valor escrito de outro jeito: continua sendo o mesmo pedido.
        var second = postTransfer(key, source, destination.getId(), "50")
                .andExpect(status().isCreated())
                .andReturn();

        var firstId = readId(first.getResponse().getContentAsString());
        var secondId = readId(second.getResponse().getContentAsString());

        assertThat(secondId).as("same transfer returned").isEqualTo(firstId);
        assertThat(second.getResponse().getHeader("Location"))
                .isEqualTo(first.getResponse().getHeader("Location"));

        // Deposito + uma transferencia.
        assertThat(transferRepository.count()).as("transfers in the database").isEqualTo(2);
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(source.getId()))
                .as("source balance").isEqualByComparingTo("50.00");
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(destination.getId()))
                .as("destination balance").isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Same Idempotency-Key and different body: returns 422 and creates nothing")
    void shouldRejectRepeatedKeyWithDifferentBody() throws Exception {
        var source = createAccountWithBalance("John Doe", "88461276094", "100.00");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        var key = UUID.randomUUID();

        postTransfer(key, source, destination.getId(), "50.00")
                .andExpect(status().isCreated());

        postTransfer(key, source, destination.getId(), "70.00")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Idempotency-Key reused"))
                .andExpect(jsonPath("$.detail").value("The Idempotency-Key has already been used with a different request."));

        assertThat(transferRepository.count()).as("transfers in the database").isEqualTo(2);
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(source.getId()))
                .as("source balance").isEqualByComparingTo("50.00");
    }

    @Test
    @DisplayName("Same Idempotency-Key sent in parallel: only one transfer is created and every request gets it")
    void shouldCreateOnlyOneTransferWhenSameKeyArrivesInParallel() throws InterruptedException {
        var source = createAccountWithBalance("John Doe", "88461276094", "1000.00");
        var destination = testData.createAccount("Jane Doe", "12345678909");
        var key = UUID.randomUUID();
        var request = new TransferEntry(source.getId(), destination.getId(), new BigDecimal("10.00"));

        Queue<Long> returnedIds = new ConcurrentLinkedQueue<>();
        Queue<Throwable> unexpectedErrors = new ConcurrentLinkedQueue<>();

        var startGate = new CountDownLatch(1);
        var finishLine = new CountDownLatch(PARALLEL_REQUESTS);
        ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS);

        for (int i = 0; i < PARALLEL_REQUESTS; i++) {
            executor.submit(() -> {
                try {
                    startGate.await();
                    Transfer transfer = idempotencyService.createTransfer(source.getUserId(), key, request);
                    returnedIds.add(transfer.getId());
                } catch (Throwable e) {
                    unexpectedErrors.add(e);
                } finally {
                    finishLine.countDown();
                }
            });
        }

        startGate.countDown();

        boolean finished = finishLine.await(60, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).as("all requests finished within the time limit").isTrue();
        assertThat(unexpectedErrors).as("unexpected errors").isEmpty();
        assertThat(returnedIds).as("returned transfers").hasSize(PARALLEL_REQUESTS);
        assertThat(returnedIds.stream().distinct().count()).as("distinct transfer ids").isEqualTo(1);

        assertThat(transferRepository.count()).as("transfers in the database").isEqualTo(2);
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(source.getId()))
                .as("source balance").isEqualByComparingTo("990.00");
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(destination.getId()))
                .as("destination balance").isEqualByComparingTo("10.00");
    }

    private Account createAccountWithBalance(String name, String document, String amount) {
        var account = testData.createAccount(name, document);
        transferService.createDeposit(account.getUserId(), account.getId(), new DepositEntry(new BigDecimal(amount)));
        return account;
    }

    private ResultActions postTransfer(UUID key, Account from, Long to, String amount) throws Exception {
        return mockMvc.perform(post("/transfers")
                .with(asOwnerOf(from))
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"fromAccountId": %d, "toAccountId": %d, "amount": %s}
                    """.formatted(from.getId(), to, amount)));
    }

    private static Long readId(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
}
