package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.account.dto.DataAccountCreation;
import com.springboot.accounts_service.model.account.exception.AccountAlreadyExistsException;
import com.springboot.accounts_service.model.account.exception.AccountNotFoundException;
import com.springboot.accounts_service.model.account.exception.DocumentAlreadyRegisteredException;
import com.springboot.accounts_service.model.account.exception.InvalidDocumentException;
import com.springboot.accounts_service.model.validation.CpfUtils;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.LedgerEntryRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public AccountService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public Account createAccount(Long userId, DataAccountCreation data) {

        if (accountRepository.existsByUserId(userId)) {
            throw new AccountAlreadyExistsException();
        }

        var document = CpfUtils.normalizeDocument(data.document());

        if (!CpfUtils.isValid(document)) {
            throw new InvalidDocumentException();
        }

        if (!validateDocumentUniqueness(document)) {
            throw new DocumentAlreadyRegisteredException();
        }

        var account = new Account(userId, data.ownerName(), document);

        try {
            return accountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            if (isDocumentUniqueViolation(e)) {
                throw new DocumentAlreadyRegisteredException();
            }

            if (isUserUniqueViolation(e)) {
                throw new AccountAlreadyExistsException();
            }

            throw e;
        }
    }

    public Account fetchMyAccount(Long userId) {
        return accountRepository.findByUserId(userId).orElseThrow(AccountNotFoundException::new);
    }

    public Account fetchAccount(Long userId, Long id) {
        var account =  accountRepository.findByIdAndUserId(id, userId)
                .orElseThrow(AccountNotFoundException::new);

        if (account.getAccountType() != AccountType.CUSTOMER) {
            throw new AccountNotFoundException();
        }

        return account;
    }

    @Transactional(readOnly = true)
    public BigDecimal getBalance(Long userId, Long id) {
        fetchAccount(userId, id);

        return ledgerEntryRepository.calculateBalanceByAccountId(id);
    }


    private boolean validateDocumentUniqueness(String document) {
        return !accountRepository.existsByDocument(document);
    }

    private boolean isDocumentUniqueViolation(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cve
                && cve.getConstraintName() != null
                && cve.getConstraintName().contains("uk_document");
    }

    private boolean isUserUniqueViolation(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cve
                && cve.getConstraintName() != null
                && cve.getConstraintName().contains("uk_accounts_user");
    }


}
