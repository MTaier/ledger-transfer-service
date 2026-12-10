package com.springboot.accounts_service.model.user;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

@Entity(name = "User")
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Email
    private String email;

    @NotBlank
    private String hashPassword;

    @NotNull
    private LocalDateTime createdAt;

    protected User() {
    }

    public User(String email, String hashPassword) {
        this.email = email;
        this.hashPassword = hashPassword;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getHashPassword() {
        return hashPassword;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

}
