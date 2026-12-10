package com.springboot.accounts_service.repository;

import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.support.TestDataFactory;
import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// @DataJpaTest sobe só a camada de persistência (entidades, repositories, Flyway),
// sem controllers nem services. Cada teste roda numa transação que é desfeita no fim,
// então um teste não enxerga os dados gravados por outro.
@DataJpaTest
// Sem esta linha o Spring tentaria trocar o MySQL por um banco em memória (H2).
// Queremos testar contra o MySQL de verdade, então mandamos não trocar nada.
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
// É este import que sobe o MySQL 8.4 no Docker e aponta o datasource para ele.
// Faltava ele: sem o container, o Spring caía no application.properties (localhost + ${DB_USERNAME}).
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
class AccountRepositoryTest {

    // CPF válido (dígitos verificadores corretos), já normalizado, como o service grava.
    private static final String VALID_DOCUMENT = "12345678909";

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TestDataFactory testData;

    @Test
    @DisplayName("Generates an id when an account is saved")
    void shouldGenerateIdWhenAccountIsPersisted() {
        var account = new Account(testData.createUser().getId(), "John Doe", VALID_DOCUMENT);

        // saveAndFlush força o INSERT agora, então o id gerado pelo AUTO_INCREMENT já volta preenchido.
        var savedAccount = accountRepository.saveAndFlush(account);

        assertThat(savedAccount.getId()).isNotNull().isPositive();
    }

    @Test
    @DisplayName("Finds a saved account by id")
    void shouldFindAccountById() {
        var savedAccount = accountRepository.saveAndFlush(new Account(testData.createUser().getId(), "John Doe", VALID_DOCUMENT));

        var found = accountRepository.findById(savedAccount.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getOwnerName()).isEqualTo("John Doe");
        assertThat(found.get().getDocument()).isEqualTo(VALID_DOCUMENT);
    }

    @Test
    @DisplayName("Returns empty when the account id does not exist")
    void shouldReturnEmptyWhenAccountDoesNotExist() {
        assertThat(accountRepository.findById(999_999L)).isEmpty();
    }

    @Test
    @DisplayName("Reports true for a CPF that is already registered")
    void shouldReportExistingDocument() {
        accountRepository.saveAndFlush(new Account(testData.createUser().getId(), "John Doe", VALID_DOCUMENT));

        assertThat(accountRepository.existsByDocument(VALID_DOCUMENT)).isTrue();
    }

    @Test
    @DisplayName("Reports false for a CPF that is not registered")
    void shouldReportMissingDocument() {
        assertThat(accountRepository.existsByDocument(VALID_DOCUMENT)).isFalse();
    }

    @Test
    @DisplayName("Database rejects two accounts with the same CPF")
    void shouldRejectDuplicateDocuments() {
        accountRepository.saveAndFlush(new Account(testData.createUser().getId(), "John Doe", VALID_DOCUMENT));
        var duplicate = new Account(testData.createUser().getId(), "Jane Doe", VALID_DOCUMENT);

        // Quem barra aqui é a UNIQUE KEY uk_document do banco, não o código Java.
        assertThatThrownBy(() -> accountRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Finds the CASH account created by the migration")
    void shouldFindCashAccountByType() {
        assertThat(accountRepository.findByAccountType(AccountType.CASH))
                .isPresent()
                .get()
                .extracting(Account::getAccountType)
                .isEqualTo(AccountType.CASH);
    }

    @Test
    @DisplayName("A new account is CUSTOMER and not CASH")
    void shouldReportNewAccountAsCustomer() {
        var savedAccount = accountRepository.saveAndFlush(new Account(testData.createUser().getId(), "John Doe", VALID_DOCUMENT));

        var accountId = savedAccount.getId();

        assertThat(accountRepository.existsByIdAndAccountType(accountId, AccountType.CUSTOMER)).isTrue();
        assertThat(accountRepository.existsByIdAndAccountType(accountId, AccountType.CASH)).isFalse();
    }

    @Test
    @DisplayName("Finds an account by id only together with its owner")
    void shouldFindAccountByIdAndOwner() {
        var owner = testData.createUser();
        var otherUser = testData.createUser();
        var account = accountRepository.saveAndFlush(new Account(owner.getId(), "John Doe", VALID_DOCUMENT));

        assertThat(accountRepository.findByIdAndUserId(account.getId(), owner.getId())).isPresent();
        assertThat(accountRepository.findByIdAndUserId(account.getId(), otherUser.getId())).isEmpty();
    }

    @Test
    @DisplayName("Finds the account of a user and reports whether the user already has one")
    void shouldFindAccountByOwner() {
        var owner = testData.createUser();
        var userWithoutAccount = testData.createUser();
        var account = accountRepository.saveAndFlush(new Account(owner.getId(), "John Doe", VALID_DOCUMENT));

        assertThat(accountRepository.findByUserId(owner.getId()))
                .isPresent()
                .get()
                .extracting(Account::getId)
                .isEqualTo(account.getId());
        assertThat(accountRepository.existsByUserId(owner.getId())).isTrue();
        assertThat(accountRepository.existsByUserId(userWithoutAccount.getId())).isFalse();
    }

    @Test
    @DisplayName("Database rejects a second account for the same user")
    void shouldRejectSecondAccountForSameUser() {
        var owner = testData.createUser();
        accountRepository.saveAndFlush(new Account(owner.getId(), "John Doe", VALID_DOCUMENT));
        var second = new Account(owner.getId(), "John Doe", "88461276094");

        // Quem barra aqui e a UNIQUE uk_accounts_user da V8.
        assertThatThrownBy(() -> accountRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Database rejects a customer account without an owner")
    void shouldRejectCustomerAccountWithoutOwner() {
        var orphan = new Account(null, "John Doe", VALID_DOCUMENT);

        // Quem barra aqui e a CHECK ck_accounts_owner da V8.
        assertThatThrownBy(() -> accountRepository.saveAndFlush(orphan))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
