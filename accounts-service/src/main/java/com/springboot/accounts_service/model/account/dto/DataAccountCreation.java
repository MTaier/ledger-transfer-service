package com.springboot.accounts_service.model.account.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DataAccountCreation(

        @NotBlank
        @Size(max = 150)
        @Schema(description = "Nome do titular, até 150 caracteres", example = "John Doe")
        String ownerName,

        @NotBlank
        @Pattern(regexp = "^\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2}$")
        @Schema(description = "CPF com ou sem máscara", example = "884.612.760-94")
        String document) {
}
