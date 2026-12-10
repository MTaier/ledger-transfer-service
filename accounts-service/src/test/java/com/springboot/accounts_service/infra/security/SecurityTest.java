package com.springboot.accounts_service.infra.security;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jose.proc.SecurityContext;
import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.support.TestDataFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Testa a seguranca de ponta a ponta, com tokens de verdade no header Authorization,
 * passando pelo filtro do resource server, e nao pelo atalho jwt() dos outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, TestDataFactory.class})
@Transactional
class SecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private SecurityExceptionHandler securityExceptionHandler;

    @Autowired
    private TestDataFactory testData;

    @ParameterizedTest(name = "{0} {1} without a token returns 401")
    @CsvSource({
            "GET,  /accounts/me",
            "GET,  /accounts/1",
            "GET,  /accounts/1/balance",
            "POST, /accounts",
            "POST, /accounts/1/deposits",
            "POST, /transfers",
            "GET,  /transfers/1"
    })
    @DisplayName("Every protected route returns 401 ProblemDetail without a token")
    void shouldRejectProtectedRoutesWithoutToken(String method, String path) throws Exception {
        mockMvc.perform(request(HttpMethod.valueOf(method), path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.instance").value(path));
    }

    @Test
    @DisplayName("A malformed token returns 401")
    void shouldRejectMalformedToken() throws Exception {
        getMyAccount("not-a-jwt")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    @DisplayName("A token signed with another secret returns 401, and the body does not leak the decoder message")
    void shouldRejectTokenSignedWithAnotherSecret() throws Exception {
        var otherKey = new SecretKeySpec(
                "another-secret-with-more-than-32-bytes".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var otherEncoder = new NimbusJwtEncoder(new ImmutableSecret<SecurityContext>(otherKey));
        var now = Instant.now();
        var token = encode(otherEncoder, "1", now, now.plus(1, ChronoUnit.HOURS));

        var body = getMyAccount(token)
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContainIgnoringCase("signature");
    }

    @Test
    @DisplayName("An expired token returns 401")
    void shouldRejectExpiredToken() throws Exception {
        var user = testData.createUser();
        var now = Instant.now();
        // Expirou ha 1 hora: bem alem da tolerancia de 60 segundos do validador.
        var token = encode(jwtEncoder, user.getId().toString(), now.minus(2, ChronoUnit.HOURS), now.minus(1, ChronoUnit.HOURS));

        getMyAccount(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Unauthorized"));
    }

    @Test
    @DisplayName("A valid token issued by the API reaches the controller")
    void shouldAcceptValidToken() throws Exception {
        var account = testData.createAccount("John Doe", "88461276094");
        var token = tokenService.generateToken(account.getUserId());

        getMyAccount(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(account.getId()));
    }

    @Test
    @DisplayName("Full flow: register, log in and use the token to create and read an account")
    void shouldRegisterLoginAndUseToken() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email": "flow@email.com", "password": "senha12345"}
                            """))
                .andExpect(status().isCreated());

        var loginBody = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email": "flow@email.com", "password": "senha12345"}
                            """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(loginBody, "$.token");

        mockMvc.perform(post("/accounts")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"ownerName": "Flow User", "document": "884.612.760-94"}
                            """))
                .andExpect(status().isCreated());

        getMyAccount(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerName").value("Flow User"));
    }

    @Test
    @DisplayName("Public routes work without a token")
    void shouldKeepPublicRoutesOpen() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email": "public@email.com", "password": "senha12345"}
                            """))
                .andExpect(status().isCreated());

        // Chegou ao controller: o 401 aqui e de credencial errada, nao de falta de token.
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email": "public@email.com", "password": "senhaerrada"}
                            """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid credentials"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("The access denied handler answers 403 as ProblemDetail")
    void shouldWriteForbiddenAsProblemDetail() throws Exception {
        // Ainda nao ha papeis, entao nenhuma rota leva a um 403 pela API.
        // O handler e chamado direto para garantir o formato quando isso existir.
        var request = new MockHttpServletRequest("GET", "/accounts/1");
        var response = new MockHttpServletResponse();

        securityExceptionHandler.handle(request, response, new AccessDeniedException("denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).isEqualTo("application/problem+json");
        assertThat(response.getContentAsString())
                .contains("\"title\":\"Forbidden\"")
                .contains("\"status\":403")
                .contains("\"instance\":\"/accounts/1\"");
    }

    private ResultActions getMyAccount(String token) throws Exception {
        return mockMvc.perform(get("/accounts/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static String encode(JwtEncoder encoder, String subject, Instant issuedAt, Instant expiresAt) {
        var claims = JwtClaimsSet.builder()
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
