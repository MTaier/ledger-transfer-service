package com.springboot.accounts_service.model.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.springboot.accounts_service.model.user.User;

import java.time.LocalDateTime;

public record UserDetailsData(
        @Schema(example = "1") Long id,
        @Schema(example = "john@example.com") String email,
        @Schema(example = "2026-12-10T20:00:00") LocalDateTime createdAt) {

    public UserDetailsData(User user) {
        this(user.getId(), user.getEmail(), user.getCreatedAt());
    }
}
