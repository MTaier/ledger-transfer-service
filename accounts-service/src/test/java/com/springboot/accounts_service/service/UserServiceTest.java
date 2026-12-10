package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.user.User;
import com.springboot.accounts_service.model.user.dto.UserCreationData;
import com.springboot.accounts_service.model.user.exception.EmailAlreadyExistsException;
import com.springboot.accounts_service.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final UserCreationData DATA = new UserCreationData("ana@email.com", "senha12345");

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;

    @Test
    @DisplayName("Creates the user with the encoded password, never the plain one")
    void shouldCreateUserWithEncodedPassword() {
        when(userRepository.findByEmail("ana@email.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("senha12345")).thenReturn("encoded-password");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var user = userService.createUser(DATA);

        assertThat(user.getEmail()).isEqualTo("ana@email.com");
        assertThat(user.getHashPassword()).isEqualTo("encoded-password");
    }

    @Test
    @DisplayName("Throws EmailAlreadyExistsException and saves nothing when the email is taken")
    void shouldRejectDuplicateEmail() {
        when(userRepository.findByEmail("ana@email.com"))
                .thenReturn(Optional.of(new User("ana@email.com", "hash")));

        assertThatThrownBy(() -> userService.createUser(DATA))
                .isInstanceOf(EmailAlreadyExistsException.class);

        verify(userRepository, never()).saveAndFlush(any(User.class));
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    @DisplayName("Maps a concurrent unique-email violation to EmailAlreadyExistsException")
    void shouldRejectDuplicateEmailOnConcurrentInsert() {
        when(userRepository.findByEmail("ana@email.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("senha12345")).thenReturn("encoded-password");

        var violation = new ConstraintViolationException("Duplicate email", new SQLException(), "uk_users_email");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("Unique constraint violation", violation));

        assertThatThrownBy(() -> userService.createUser(DATA))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    @DisplayName("Rethrows integrity violations that are not about the email")
    void shouldRethrowOtherIntegrityViolations() {
        when(userRepository.findByEmail("ana@email.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("senha12345")).thenReturn("encoded-password");

        var violation = new ConstraintViolationException("Other", new SQLException(), "some_other_constraint");
        var integrityViolation = new DataIntegrityViolationException("Integrity constraint violation", violation);
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(integrityViolation);

        assertThatThrownBy(() -> userService.createUser(DATA))
                .isSameAs(integrityViolation);
    }
}
