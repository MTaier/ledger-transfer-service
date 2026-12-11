package com.springboot.accounts_service.model.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserLoginData(

        @NotBlank
        @Email
        @Size(max = 254)
        @Schema(example = "john@example.com")
        String email,

        @NotBlank
        @Schema(example = "senha-forte-123")
        String password) {
}
