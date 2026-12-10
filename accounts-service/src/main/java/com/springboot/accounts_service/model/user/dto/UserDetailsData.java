package com.springboot.accounts_service.model.user.dto;

import com.springboot.accounts_service.model.user.User;

import java.time.LocalDateTime;

public record UserDetailsData(Long id, String email, LocalDateTime createdAt) {

    public UserDetailsData(User user) {
        this(user.getId(), user.getEmail(), user.getCreatedAt());
    }
}
