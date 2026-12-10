package com.springboot.accounts_service.controller;

import com.jayway.jsonpath.JsonPath;
import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import com.springboot.accounts_service.repository.TransferRepository;
import com.springboot.accounts_service.support.TestDataFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static com.springboot.accounts_service.support.AuthTestSupport.asOwnerOf;
import static com.springboot.accounts_service.support.AuthTestSupport.asUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cada usuario so enxerga e movimenta a propria conta.
 * Conta ou transferencia de outra pessoa responde 404, igual a um id que nao existe,
 * para nao confirmar que aquele id pertence a alguem.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
@Transactional
class OwnershipTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TestDataFactory testData;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    private Account ana;
    private Account bruno;

    @BeforeEach
    void createAccounts() throws Exception {
        ana = testData.createAccount("Ana", "88461276094");
        bruno = testData.createAccount("Bruno", "12345678909");
        deposit(ana, "100.00");
    }

    @Test
    @DisplayName("POST /accounts returns 409 Account already exists when the user already has an account")
    void shouldRejectSecondAccountForSameUser() throws Exception {
        mockMvc.perform(post("/accounts")
                        .with(asOwnerOf(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"ownerName": "Ana", "document": "390.533.447-05"}
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Account already exists"))
                .andExpect(jsonPath("$.detail").value("This user already has an account."));
    }

    @Test
    @DisplayName("Reading another user's account or balance returns 404")
    void shouldHideAccountOfAnotherUser() throws Exception {
        mockMvc.perform(get("/accounts/{id}", bruno.getId()).with(asOwnerOf(ana)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"));

        mockMvc.perform(get("/accounts/{id}/balance", bruno.getId()).with(asOwnerOf(ana)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"));
    }

    @Test
    @DisplayName("Depositing into another user's account returns 404 and moves no money")
    void shouldRejectDepositIntoAccountOfAnotherUser() throws Exception {
        mockMvc.perform(post("/accounts/{id}/deposits", bruno.getId())
                        .with(asOwnerOf(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"amount": 10.00}
                            """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"));

        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(bruno.getId())).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("Transferring to another user's account is allowed")
    void shouldAllowTransferToAccountOfAnotherUser() throws Exception {
        transfer(asOwnerOf(ana), UUID.randomUUID(), ana, bruno, "30.00")
                .andExpect(status().isCreated());

        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(bruno.getId())).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("Transferring from another user's account returns 404 and creates nothing")
    void shouldRejectTransferFromAccountOfAnotherUser() throws Exception {
        deposit(bruno, "100.00");
        var transfersBefore = transferRepository.count();

        transfer(asOwnerOf(ana), UUID.randomUUID(), bruno, ana, "10.00")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"))
                .andExpect(jsonPath("$.detail").value("Source account not found."));

        assertThat(transferRepository.count()).isEqualTo(transfersBefore);
        assertThat(ledgerEntryRepository.calculateBalanceByAccountId(bruno.getId())).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("GET /transfers/{id} answers both participants and returns 404 to anyone else")
    void shouldShowTransferOnlyToItsParticipants() throws Exception {
        var carla = testData.createUser();
        var body = transfer(asOwnerOf(ana), UUID.randomUUID(), ana, bruno, "30.00")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var transferId = ((Number) JsonPath.read(body, "$.id")).longValue();

        mockMvc.perform(get("/transfers/{id}", transferId).with(asOwnerOf(ana)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/transfers/{id}", transferId).with(asOwnerOf(bruno)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/transfers/{id}", transferId).with(asUser(carla.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Transfer not found"));
    }

    @Test
    @DisplayName("Another user reusing an Idempotency-Key with the same body gets 422, never the original transfer")
    void shouldRejectIdempotencyKeyReusedByAnotherUser() throws Exception {
        var key = UUID.randomUUID();

        transfer(asOwnerOf(ana), key, ana, bruno, "30.00")
                .andExpect(status().isCreated());
        var transfersAfterFirst = transferRepository.count();

        // Mesmo corpo e mesma chave: so muda quem envia.
        transfer(asOwnerOf(bruno), key, ana, bruno, "30.00")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Idempotency-Key reused"))
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.fromAccountId").doesNotExist());

        assertThat(transferRepository.count()).isEqualTo(transfersAfterFirst);
    }

    private void deposit(Account account, String amount) throws Exception {
        mockMvc.perform(post("/accounts/{id}/deposits", account.getId())
                        .with(asOwnerOf(account))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"amount": %s}
                            """.formatted(amount)))
                .andExpect(status().isCreated());
    }

    private ResultActions transfer(RequestPostProcessor user, UUID key, Account from, Account to, String amount) throws Exception {
        return mockMvc.perform(post("/transfers")
                .with(user)
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"fromAccountId": %d, "toAccountId": %d, "amount": %s}
                    """.formatted(from.getId(), to.getId(), amount)));
    }
}
