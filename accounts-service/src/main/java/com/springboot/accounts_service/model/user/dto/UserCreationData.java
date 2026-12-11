package com.springboot.accounts_service.model.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserCreationData(

        @NotBlank
        @Email
        @Size(max = 254)
        @Schema(description = "E-mail usado no login", example = "john@example.com")
        String email,

        @NotBlank
        @Size(min = 8, max = 72)
        @Schema(description = "De 8 a 72 caracteres", example = "senha-forte-123")
        String password) {
}
