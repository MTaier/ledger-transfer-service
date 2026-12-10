package com.springboot.accounts_service.support;

import com.springboot.accounts_service.model.account.Account;
import com.springboot.accounts_service.model.account.AccountType;
import com.springboot.accounts_service.model.user.User;
import com.springboot.accounts_service.repository.AccountRepository;
import com.springboot.accounts_service.repository.UserRepository;
import org.springframework.boot.test.context.TestComponent;

import java.util.UUID;

/**
 * Cria usuarios e contas para os testes que usam o banco.
 * Desde a V8 toda conta de cliente precisa de um dono (ck_accounts_owner),
 * entao cada conta criada aqui ganha um usuario proprio.
 * Entra em cada teste por @Import(TestDataFactory.class).
 */
@TestComponent
public class TestDataFactory {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;

    public TestDataFactory(UserRepository userRepository, AccountRepository accountRepository) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
    }

    // O hash nao precisa ser real: estes usuarios nunca fazem login pela API.
    public User createUser() {
        return userRepository.save(new User("user-" + UUID.randomUUID() + "@test.com", "not-a-real-hash"));
    }

    public Account createAccount(String ownerName, String document) {
        return accountRepository.save(new Account(createUser().getId(), ownerName, document));
    }

    // Para os testes sem @Transactional: as contas saem antes dos usuarios por causa da FK.
    public void deleteCustomerAccountsAndUsers() {
        accountRepository.deleteByAccountType(AccountType.CUSTOMER);
        userRepository.deleteAll();
    }
}
