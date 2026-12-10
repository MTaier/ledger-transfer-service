package com.springboot.accounts_service.support;

import com.springboot.accounts_service.model.account.Account;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * Autentica uma requisicao do MockMvc sem passar pelo login.
 * O jwt() do spring-security-test coloca um token ja validado no contexto de seguranca,
 * com o subject igual ao id do usuario, que e o que os controllers leem.
 * Os testes de seguranca (assinatura, expiracao) usam tokens de verdade em SecurityTest.
 */
public final class AuthTestSupport {

    private AuthTestSupport() {
    }

    public static RequestPostProcessor asUser(Long userId) {
        return jwt().jwt(token -> token.subject(String.valueOf(userId)));
    }

    public static RequestPostProcessor asOwnerOf(Account account) {
        return asUser(account.getUserId());
    }
}
