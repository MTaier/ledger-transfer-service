package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.TestcontainersConfiguration;
import com.springboot.accounts_service.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class UserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("POST /users returns 201 with id, email and createdAt, and never the password")
    void shouldRegisterUser() throws Exception {
        register("ana@email.com", "senha12345")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("ana@email.com"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.hashPassword").doesNotExist());
    }

    @Test
    @DisplayName("POST /users stores the password as a BCrypt hash, never in plain text")
    void shouldStoreHashedPassword() throws Exception {
        register("ana@email.com", "senha12345").andExpect(status().isCreated());

        var user = userRepository.findByEmail("ana@email.com").orElseThrow();

        assertThat(user.getHashPassword()).isNotEqualTo("senha12345");
        assertThat(user.getHashPassword()).startsWith("$2");
        assertThat(passwordEncoder.matches("senha12345", user.getHashPassword())).isTrue();
    }

    @Test
    @DisplayName("POST /users returns 409 Email already exists for a repeated email")
    void shouldRejectDuplicateEmail() throws Exception {
        register("ana@email.com", "senha12345").andExpect(status().isCreated());

        register("ana@email.com", "outrasenha123")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Email already exists"))
                .andExpect(jsonPath("$.detail").value("A user with this email address already exists."));
    }

    @Test
    @DisplayName("POST /users returns 400 with field errors for an invalid email and a short password")
    void shouldRejectInvalidData() throws Exception {
        register("not-an-email", "123")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid data"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }

    private ResultActions register(String email, String password) throws Exception {
        return mockMvc.perform(post("/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email": "%s", "password": "%s"}
                    """.formatted(email, password)));
    }
}
