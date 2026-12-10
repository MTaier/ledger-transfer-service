package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.dto.DataAccountCreation;
import com.springboot.accounts_service.model.account.exception.AccountAlreadyExistsException;
import com.springboot.accounts_service.model.account.exception.AccountNotFoundException;
import com.springboot.accounts_service.model.account.exception.DocumentAlreadyRegisteredException;
import com.springboot.accounts_service.model.account.exception.InvalidDocumentException;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AccountServiceTest {

    private static final Long USER_ID = 10L;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private AccountService accountService;

    @Test
    @DisplayName("Creates an account with normalized CPF, owned by the user")
    void shouldCreateAccountSuccessfully() {
        var data = new DataAccountCreation(
                "John Doe",
                "88461276094"
        );

        when(accountRepository.existsByDocument("88461276094"))
                .thenReturn(false);

        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var result = accountService.createAccount(USER_ID, data);

        assertThat(result).isNotNull();
        assertThat(result.getUserId()).isEqualTo(USER_ID);
        assertThat(result.getOwnerName()).isEqualTo("John Doe");
        assertThat(result.getDocument()).isEqualTo("88461276094");

        verify(accountRepository).existsByDocument("88461276094");
        verify(accountRepository).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Throws AccountAlreadyExistsException and saves nothing when the user already has an account")
    void shouldRejectSecondAccountForSameUser() {
        var data = new DataAccountCreation("John Doe", "884.612.760-94");

        when(accountRepository.existsByUserId(USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isInstanceOf(AccountAlreadyExistsException.class);

        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Maps a concurrent unique-user violation to AccountAlreadyExistsException")
    void shouldRejectSecondAccountOnConcurrentInsert() {
        var data = new DataAccountCreation("John Doe", "884.612.760-94");

        when(accountRepository.existsByDocument("88461276094")).thenReturn(false);

        var constraintViolation = new ConstraintViolationException(
                "Duplicate user",
                new SQLException(),
                "uk_accounts_user"
        );

        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException("Unique constraint violation", constraintViolation));

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isInstanceOf(AccountAlreadyExistsException.class);
    }

    @Test
    @DisplayName("Throws InvalidDocumentException for an invalid CPF")
    void shouldRejectInvalidCpf() {
        var data = new DataAccountCreation(
                "John Doe",
                "884.612.760-95"
        );

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isInstanceOf(InvalidDocumentException.class);

        verify(accountRepository, never()).existsByDocument(anyString());
        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Throws DocumentAlreadyRegisteredException when the CPF already exists")
    void shouldRejectDuplicateCpf() {
        var data = new DataAccountCreation(
                "John Doe",
                "884.612.760-94"
        );

        when(accountRepository.existsByDocument("88461276094"))
                .thenReturn(true);

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isInstanceOf(DocumentAlreadyRegisteredException.class);

        verify(accountRepository).existsByDocument("88461276094");
        verify(accountRepository, never()).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Maps a concurrent unique-CPF violation to DocumentAlreadyRegisteredException")
    void shouldRejectDuplicateCpfOnConcurrentInsert() {
        var data = new DataAccountCreation(
                "John Doe",
                "884.612.760-94"
        );

        when(accountRepository.existsByDocument("88461276094"))
                .thenReturn(false);

        var constraintViolation = new ConstraintViolationException(
                "Duplicate document",
                new SQLException(),
                "uk_document"
        );

        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "Unique constraint violation",
                        constraintViolation
                ));

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isInstanceOf(DocumentAlreadyRegisteredException.class);

        verify(accountRepository).existsByDocument("88461276094");
        verify(accountRepository).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Rethrows integrity violations that are not about the CPF or the owner")
    void shouldNotTreatOtherIntegrityViolationAsDuplicateDocument() {
        var data = new DataAccountCreation(
                "John Doe",
                "884.612.760-94"
        );

        when(accountRepository.existsByDocument("88461276094"))
                .thenReturn(false);

        var constraintViolation = new ConstraintViolationException(
                "Not null constraint violation",
                new SQLException(),
                "uk_owner_name"
        );

        var integrityViolation = new DataIntegrityViolationException(
                "Integrity constraint violation",
                constraintViolation
        );

        when(accountRepository.saveAndFlush(any(Account.class)))
                .thenThrow(integrityViolation);

        assertThatThrownBy(() -> accountService.createAccount(USER_ID, data))
                .isSameAs(integrityViolation);

        verify(accountRepository).existsByDocument("88461276094");
        verify(accountRepository).saveAndFlush(any(Account.class));
    }

    @Test
    @DisplayName("Throws AccountNotFoundException when the account does not exist or belongs to another user")
    void shouldThrowWhenAccountIsNotFoundForUser() {
        Long accountId = 999L;

        when(accountRepository.findByIdAndUserId(accountId, USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.fetchAccount(USER_ID, accountId))
                .isInstanceOf(AccountNotFoundException.class);

        verify(accountRepository).findByIdAndUserId(accountId, USER_ID);
    }

    @Test
    @DisplayName("Returns the account of the user")
    void shouldFetchMyAccount() {
        var account = new Account(USER_ID, "John Doe", "88461276094");

        when(accountRepository.findByUserId(USER_ID)).thenReturn(Optional.of(account));

        assertThat(accountService.fetchMyAccount(USER_ID)).isSameAs(account);
    }

    @Test
    @DisplayName("Throws AccountNotFoundException when the user has no account yet")
    void shouldThrowWhenUserHasNoAccount() {
        when(accountRepository.findByUserId(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.fetchMyAccount(USER_ID))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    @DisplayName("Returns the ledger balance of an account owned by the user")
    void shouldReturnBalanceWhenAccountExists() {
        Long accountId = 1L;

        when(accountRepository.findByIdAndUserId(accountId, USER_ID))
                .thenReturn(Optional.of(new Account(USER_ID, "John Doe", "88461276094")));
        when(ledgerEntryRepository.calculateBalanceByAccountId(accountId)).thenReturn(new BigDecimal("500.00"));

        var result = accountService.getBalance(USER_ID, accountId);

        assertThat(result).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    @DisplayName("Throws AccountNotFoundException and skips the balance query when the account is not the user's")
    void shouldThrowWhenAccountDoesNotExistOnBalance() {
        Long accountId = 999L;

        when(accountRepository.findByIdAndUserId(accountId, USER_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getBalance(USER_ID, accountId))
                .isInstanceOf(AccountNotFoundException.class);

        verify(ledgerEntryRepository, never()).calculateBalanceByAccountId(accountId);
    }
}
