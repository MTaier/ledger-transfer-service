package com.springboot.accounts_service.controller;

import com.jayway.jsonpath.JsonPath;
import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AuthControllerTest {

    private static final String EMAIL = "ana@email.com";
    private static final String PASSWORD = "senha12345";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void registerUser() throws Exception {
        mockMvc.perform(post("/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email": "%s", "password": "%s"}
                            """.formatted(EMAIL, PASSWORD)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("POST /auth/login returns 200 with a Bearer token that expires in 3600 seconds")
    void shouldLoginWithCorrectCredentials() throws Exception {
        login(EMAIL, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.type").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    @DisplayName("The login token is signed by the API, carries the user id as subject and expires in 1 hour")
    void shouldIssueTokenWithUserIdAsSubject() throws Exception {
        var body = login(EMAIL, PASSWORD).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");

        // O decoder da propria aplicacao confere a assinatura; se ela nao bater, lanca excecao.
        var jwt = jwtDecoder.decode(token);
        var user = userRepository.findByEmail(EMAIL).orElseThrow();

        assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofHours(1));
    }

    @Test
    @DisplayName("POST /auth/login returns 401 Invalid credentials for a wrong password")
    void shouldRejectWrongPassword() throws Exception {
        login(EMAIL, "senhaerrada")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid credentials"))
                .andExpect(jsonPath("$.detail").value("Invalid email or password."))
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    @DisplayName("POST /auth/login returns the same 401 for an unknown email, without revealing which part was wrong")
    void shouldRejectUnknownEmailWithSameResponse() throws Exception {
        login("ninguem@email.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Invalid credentials"))
                .andExpect(jsonPath("$.detail").value("Invalid email or password."));
    }

    @Test
    @DisplayName("POST /auth/login returns 400 with field errors when email or password is blank")
    void shouldRejectBlankFields() throws Exception {
        login("", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid data"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email": "%s", "password": "%s"}
                    """.formatted(email, password)));
    }
}
