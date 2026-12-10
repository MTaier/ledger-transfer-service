package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountStatus;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.account.exception.AccountNotFoundException;
import com.springboot.accounts_service.model.account.exception.CashAccountNotFoundException;
import com.springboot.accounts_service.model.account.exception.InactiveAccountException;
import com.springboot.accounts_service.model.ledger.LedgerEntry;
import com.springboot.accounts_service.model.ledger.LedgerEntryDirection;
import com.springboot.accounts_service.model.transfer.Transfer;
import com.springboot.accounts_service.model.transfer.TransferStatus;
import com.springboot.accounts_service.model.transfer.dto.DepositEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.model.transfer.exception.InsufficientBalanceException;
import com.springboot.accounts_service.model.transfer.exception.SameAccountTransferException;
import com.springboot.accounts_service.model.transfer.exception.TransferNotFoundException;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import com.springboot.accounts_service.repository.TransferRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension .class)
public class TransferServiceTest {

    private static final UUID IDEMPOTENCY_KEY = UUID.fromString("3f2b8c1e-7a4d-4e5f-9b6a-1c2d3e4f5a6b");
    private static final String REQUEST_HASH = "a".repeat(64);
    private static final Long USER_ID = 10L;
    private static final Long OTHER_USER_ID = 20L;

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AccountService accountService;

    @InjectMocks
    private TransferService transferService;

    @Test
    @DisplayName("Rejects a transfer to the same account without touching repositories")
    void shouldRejectTransferToSameAccount() {

        TransferEntry transfer = new TransferEntry(1L, 1L, new BigDecimal("100.00"));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(SameAccountTransferException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws AccountNotFoundException when the source account does not exist")
    void shouldRejectTransferWhenSourceAccountDoesNotExist() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.empty());
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(AccountNotFoundException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws InactiveAccountException when the destination account is not active")
    void shouldRejectTransferWhenDestinationAccountIsInactive() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");
        destinationAccount.setStatus(AccountStatus.INACTIVE);

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(InactiveAccountException.class)
                .hasMessage("Destination account is inactive or blocked.");

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws InsufficientBalanceException and saves nothing when the balance is lower than the amount")
    void shouldRejectTransferWhenBalanceIsInsufficient() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        when(ledgerEntryRepository.calculateBalanceByAccountId(1L)).thenReturn(new BigDecimal("50.00"));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(InsufficientBalanceException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Creates a transfer with one debit on the source and one credit on the destination")
    void shouldCreateTransferWithDebitAndCreditEntries() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        when(ledgerEntryRepository.calculateBalanceByAccountId(1L)).thenReturn(new BigDecimal("500.00"));

        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH);

        assertThat(result.getFromAccountId()).isEqualTo(1L);
        assertThat(result.getToAccountId()).isEqualTo(2L);
        assertThat(result.getAmount()).isEqualByComparingTo("100.00");
        assertThat(result.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        assertThat(result.getIdempotencyKey()).isEqualTo(IDEMPOTENCY_KEY);
        assertThat(result.getRequestHash()).isEqualTo(REQUEST_HASH);

        verify(transferRepository).save(any(Transfer.class));

        var entryCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(entryCaptor.capture());

        var entries = entryCaptor.getAllValues();
        var debit = entries.get(0);
        var credit = entries.get(1);

        assertThat(debit.getDirection()).isEqualTo(LedgerEntryDirection.DEBIT);
        assertThat(debit.getAccountId()).isEqualTo(1L);
        assertThat(debit.getAmount()).isEqualByComparingTo("100.00");

        assertThat(credit.getDirection()).isEqualTo(LedgerEntryDirection.CREDIT);
        assertThat(credit.getAccountId()).isEqualTo(2L);
        assertThat(credit.getAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Throws AccountNotFoundException when the destination account does not exist")
    void shouldRejectTransferWhenDestinationAccountDoesNotExist() {
        TransferEntry transfer = new TransferEntry(1L, 999999L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(999999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(AccountNotFoundException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws InactiveAccountException when the source account is not active")
    void shouldRejectTransferWhenSourceAccountIsNotActive() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");
        sourceAccount.setStatus(AccountStatus.INACTIVE);

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(InactiveAccountException.class)
                .hasMessage("Source account is inactive or blocked.");

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Creates the transfer when the balance is exactly the amount")
    void shouldAcceptTransferWhenBalanceEqualsAmount() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        when(ledgerEntryRepository.calculateBalanceByAccountId(1L)).thenReturn(new BigDecimal("100.00"));

        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH);

        assertThat(result.getFromAccountId()).isEqualTo(1L);
        assertThat(result.getToAccountId()).isEqualTo(2L);
        assertThat(result.getAmount()).isEqualByComparingTo("100.00");
        assertThat(result.getStatus()).isEqualTo(TransferStatus.COMPLETED);

        verify(transferRepository).save(any(Transfer.class));

        var entryCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(entryCaptor.capture());

        var entries = entryCaptor.getAllValues();
        var debit = entries.get(0);
        var credit = entries.get(1);

        assertThat(debit.getDirection()).isEqualTo(LedgerEntryDirection.DEBIT);
        assertThat(debit.getAccountId()).isEqualTo(1L);
        assertThat(debit.getAmount()).isEqualByComparingTo("100.00");

        assertThat(credit.getDirection()).isEqualTo(LedgerEntryDirection.CREDIT);
        assertThat(credit.getAccountId()).isEqualTo(2L);
        assertThat(credit.getAmount()).isEqualByComparingTo("100.00");
    }

    @Test
    @DisplayName("Rejects a transfer whose source is the cash account as if it did not exist")
    void shouldRejectTransferFromCashAccount() {
        TransferEntry transfer = new TransferEntry(99L, 2L, new BigDecimal("100.00"));

        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(99L)).thenReturn(Optional.empty());
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Source account not found.");

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Rejects a transfer whose destination is the cash account as if it did not exist")
    void shouldRejectTransferToCashAccount() {
        TransferEntry transfer = new TransferEntry(1L, 99L, new BigDecimal("100.00"));

        var sourceAccount = new Account(USER_ID, "John Doe", "88461276094");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Destination account not found.");

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws AccountNotFoundException and saves nothing when the source account belongs to another user")
    void shouldRejectTransferFromAccountOfAnotherUser() {
        TransferEntry transfer = new TransferEntry(1L, 2L, new BigDecimal("100.00"));

        var sourceAccount = new Account(OTHER_USER_ID, "John Doe", "88461276094");
        var destinationAccount = new Account(OTHER_USER_ID, "Jane Doe", "12345678909");

        when(accountRepository.findCustomerByIdForUpdate(1L)).thenReturn(Optional.of(sourceAccount));
        when(accountRepository.findCustomerByIdForUpdate(2L)).thenReturn(Optional.of(destinationAccount));

        assertThatThrownBy(() -> transferService.createTransfer(USER_ID, IDEMPOTENCY_KEY, transfer, REQUEST_HASH))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessage("Source account not found.");

        verify(ledgerEntryRepository, never()).calculateBalanceByAccountId(any());
        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Returns the transfer to the owner of the source account")
    void shouldFetchTransferForSourceOwner() {
        var transfer = new Transfer(1L, 2L, new BigDecimal("100.00"), TransferStatus.COMPLETED);

        when(transferRepository.findById(5L)).thenReturn(Optional.of(transfer));
        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(true);

        assertThat(transferService.fetchTransfer(USER_ID, 5L)).isSameAs(transfer);
    }

    @Test
    @DisplayName("Returns the transfer to the owner of the destination account")
    void shouldFetchTransferForDestinationOwner() {
        var transfer = new Transfer(1L, 2L, new BigDecimal("100.00"), TransferStatus.COMPLETED);

        when(transferRepository.findById(5L)).thenReturn(Optional.of(transfer));
        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(false);
        when(accountRepository.existsByIdAndUserId(2L, USER_ID)).thenReturn(true);

        assertThat(transferService.fetchTransfer(USER_ID, 5L)).isSameAs(transfer);
    }

    @Test
    @DisplayName("Throws TransferNotFoundException when the user is neither the source nor the destination")
    void shouldHideTransferFromUserOutsideIt() {
        var transfer = new Transfer(1L, 2L, new BigDecimal("100.00"), TransferStatus.COMPLETED);

        when(transferRepository.findById(5L)).thenReturn(Optional.of(transfer));
        when(accountRepository.existsByIdAndUserId(1L, USER_ID)).thenReturn(false);
        when(accountRepository.existsByIdAndUserId(2L, USER_ID)).thenReturn(false);

        assertThatThrownBy(() -> transferService.fetchTransfer(USER_ID, 5L))
                .isInstanceOf(TransferNotFoundException.class);
    }

    @Test
    @DisplayName("Creates a deposit as a transfer from the cash account, with a debit on the cash account and a credit on the customer")
    void shouldCreateDepositFromCashAccountToCustomer() {
        var deposit = new DepositEntry(new BigDecimal("100.00"));
        var cashAccount = mock(Account.class);

        when(accountService.fetchAccount(USER_ID, 1L)).thenReturn(new Account(USER_ID, "John Doe", "88461276094"));
        when(accountRepository.findByAccountType(AccountType.CASH)).thenReturn(Optional.of(cashAccount));
        when(cashAccount.getId()).thenReturn(99L);
        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = transferService.createDeposit(USER_ID, 1L, deposit);

        assertThat(result.getFromAccountId()).isEqualTo(99L);
        assertThat(result.getToAccountId()).isEqualTo(1L);
        assertThat(result.getAmount()).isEqualByComparingTo("100.00");
        assertThat(result.getStatus()).isEqualTo(TransferStatus.COMPLETED);

        var entryCaptor = ArgumentCaptor.forClass(LedgerEntry.class);
        verify(ledgerEntryRepository, times(2)).save(entryCaptor.capture());

        var debit = entryCaptor.getAllValues().get(0);
        var credit = entryCaptor.getAllValues().get(1);

        assertThat(debit.getDirection()).isEqualTo(LedgerEntryDirection.DEBIT);
        assertThat(debit.getAccountId()).isEqualTo(99L);
        assertThat(debit.getAmount()).isEqualByComparingTo("100.00");

        assertThat(credit.getDirection()).isEqualTo(LedgerEntryDirection.CREDIT);
        assertThat(credit.getAccountId()).isEqualTo(1L);
        assertThat(credit.getAmount()).isEqualByComparingTo("100.00");

        verify(ledgerEntryRepository, never()).calculateBalanceByAccountId(any());
    }

    @Test
    @DisplayName("Saves nothing when the deposit account does not exist or belongs to another user")
    void shouldRejectDepositWhenAccountIsNotFoundForUser() {
        var deposit = new DepositEntry(new BigDecimal("100.00"));

        when(accountService.fetchAccount(USER_ID, 999999L)).thenThrow(new AccountNotFoundException());

        assertThatThrownBy(() -> transferService.createDeposit(USER_ID, 999999L, deposit))
                .isInstanceOf(AccountNotFoundException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws InactiveAccountException and saves nothing when the account is not active")
    void shouldRejectDepositWhenAccountIsNotActive() {
        var deposit = new DepositEntry(new BigDecimal("100.00"));
        var account = new Account(USER_ID, "John Doe", "88461276094");
        account.setStatus(AccountStatus.INACTIVE);

        when(accountService.fetchAccount(USER_ID, 1L)).thenReturn(account);

        assertThatThrownBy(() -> transferService.createDeposit(USER_ID, 1L, deposit))
                .isInstanceOf(InactiveAccountException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }

    @Test
    @DisplayName("Throws CashAccountNotFoundException and saves nothing when the cash account is missing")
    void shouldThrowWhenCashAccountIsMissing() {
        var deposit = new DepositEntry(new BigDecimal("100.00"));

        when(accountService.fetchAccount(USER_ID, 1L)).thenReturn(new Account(USER_ID, "John Doe", "88461276094"));
        when(accountRepository.findByAccountType(AccountType.CASH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.createDeposit(USER_ID, 1L, deposit))
                .isInstanceOf(CashAccountNotFoundException.class);

        verify(transferRepository, never()).save(any(Transfer.class));
        verify(ledgerEntryRepository, never()).save(any(LedgerEntry.class));
    }
}
