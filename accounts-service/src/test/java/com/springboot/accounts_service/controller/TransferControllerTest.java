package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountStatus;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.transfer.Transfer;
import com.springboot.accounts_service.model.transfer.TransferStatus;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.TransferRepository;
import com.springboot.accounts_service.support.TestDataFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static com.springboot.accounts_service.support.AuthTestSupport.asOwnerOf;
import static com.springboot.accounts_service.support.AuthTestSupport.asUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
@Transactional
public class TransferControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private TestDataFactory testData;


    @Test
    @DisplayName("POST /transfers returns 201 with Location header and COMPLETED status")
    void shouldCreateTransfer() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        deposit(source, "100.00");

       mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("Transfer debits the source and credits the destination by the same amount")
    void shouldUpdateBalancesAfterTransfer() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        var accountId = account.getId();
        var sourceId = source.getId();

        deposit(source, "100.00");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/accounts/{accountId}/balance", accountId).with(asOwnerOf(account)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(50.00));

        mockMvc.perform(get("/accounts/{sourceId}/balance", sourceId).with(asOwnerOf(source)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(50.00));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Insufficient balance when the source has no funds")
    void shouldRejectTransferWhenBalanceIsInsufficient() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Insufficient balance"))
                .andExpect(jsonPath("$.detail").value("Insufficient funds to complete this transfer."));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Invalid transfer when source and destination are the same")
    void shouldRejectTransferToSameAccount() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(account))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(account.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Invalid transfer"))
                .andExpect(jsonPath("$.detail").value("Source and destination accounts must be different."));
    }

    @Test
    @DisplayName("POST /transfers returns 404 Account not found when the destination does not exist")
    void shouldRejectTransferWhenAccountDoesNotExist() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(account))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                            {"fromAccountId": %d, "toAccountId": 999999, "amount": 50.00}
                            """.formatted(account.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"))
                .andExpect(jsonPath("$.detail").value("Destination account not found."));
    }

    @Test
    @DisplayName("POST /transfers returns 400 Invalid data when the amount has more than 2 decimals")
    void shouldRejectInvalidTransferBody() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.000}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists())
                .andExpect(jsonPath("$.title").value("Invalid data"));
    }

    @Test
    @DisplayName("GET /transfers/{id} returns 200 with all transfer fields")
    void shouldReturnTransferById() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        var transfer = transferRepository.save(new Transfer(account.getId(), source.getId(), new BigDecimal("100.00"), TransferStatus.COMPLETED));

        var transferId = transfer.getId();

        mockMvc.perform(get("/transfers/{transferId}", transferId).with(asOwnerOf(account)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(transferId))
                .andExpect(jsonPath("$.fromAccountId").value(account.getId()))
                .andExpect(jsonPath("$.toAccountId").value(source.getId()))
                .andExpect(jsonPath("$.amount").value(100.00))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("GET /transfers/{id} returns 404 ProblemDetail when the transfer does not exist")
    void shouldReturnNotFoundWhenTransferDoesNotExist() throws Exception {
        mockMvc.perform(get("/transfers/999999").with(asUser(1L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Transfer not found"));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Account not active when the source is INACTIVE")
    void shouldRejectTransferFromInactiveAccount() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        source.setStatus(AccountStatus.INACTIVE);
        accountRepository.save(source);

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Account not active"))
                .andExpect(jsonPath("$.detail").value("Source account is inactive or blocked."));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Account not active when the source is BLOCKED")
    void shouldRejectTransferFromBlockedAccount() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        source.setStatus(AccountStatus.BLOCKED);
        accountRepository.save(source);

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Account not active"))
                .andExpect(jsonPath("$.detail").value("Source account is inactive or blocked."));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Account not active when the destination is INACTIVE")
    void shouldRejectTransferToInactiveAccount() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        account.setStatus(AccountStatus.INACTIVE);
        accountRepository.save(account);

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Account not active"))
                .andExpect(jsonPath("$.detail").value("Destination account is inactive or blocked."));
    }

    @Test
    @DisplayName("POST /transfers returns 422 Account not active when the destination is BLOCKED")
    void shouldRejectTransferToBlockedAccount() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var source = testData.createAccount("Jane Doe", "12345678909");

        account.setStatus(AccountStatus.BLOCKED);
        accountRepository.save(account);

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), account.getId())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Account not active"))
                .andExpect(jsonPath("$.detail").value("Destination account is inactive or blocked."));
    }

    @Test
    @DisplayName("POST /transfers returns 404 Account not found when the source is the cash account")
    void shouldRejectTransferFromCashAccount() throws Exception {
        var cashAccount = accountRepository.findByAccountType(AccountType.CASH).orElseThrow();
        var destination = testData.createAccount("John Doe", "88461276094");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(destination))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(cashAccount.getId(), destination.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"))
                .andExpect(jsonPath("$.detail").value("Source account not found."));
    }

    @Test
    @DisplayName("POST /transfers returns 404 Account not found when the destination is the cash account")
    void shouldRejectTransferToCashAccount() throws Exception {
        var cashAccount = accountRepository.findByAccountType(AccountType.CASH).orElseThrow();
        var source = testData.createAccount("Jane Doe", "12345678909");

        mockMvc.perform(post("/transfers")
                        .with(asOwnerOf(source))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": %d, "toAccountId": %d, "amount": 50.00}
                            """.formatted(source.getId(), cashAccount.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Account not found"))
                .andExpect(jsonPath("$.detail").value("Destination account not found."));
    }

    @Test
    @DisplayName("POST /transfers returns 400 Missing required header when Idempotency-Key is absent")
    void shouldRejectTransferWithoutIdempotencyKey() throws Exception {
        mockMvc.perform(post("/transfers")
                        .with(asUser(1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": 1, "toAccountId": 2, "amount": 50.00}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Missing required header"))
                .andExpect(jsonPath("$.detail").value("The required header 'Idempotency-Key' is missing."));
    }

    @Test
    @DisplayName("POST /transfers returns 400 Invalid Idempotency-Key when the header is not a UUID")
    void shouldRejectTransferWithInvalidIdempotencyKey() throws Exception {
        mockMvc.perform(post("/transfers")
                        .with(asUser(1L))
                        .header("Idempotency-Key", "not-a-uuid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"fromAccountId": 1, "toAccountId": 2, "amount": 50.00}
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid Idempotency-Key"))
                .andExpect(jsonPath("$.detail").value("The header 'Idempotency-Key' must contain a valid UUID."));
    }

    private void deposit(Account account, String amount) throws Exception {
        mockMvc.perform(post("/accounts/{accountId}/deposits", account.getId())
                        .with(asOwnerOf(account))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"amount": %s}
                            """.formatted(amount)))
                .andExpect(status().isCreated());
    }
}
