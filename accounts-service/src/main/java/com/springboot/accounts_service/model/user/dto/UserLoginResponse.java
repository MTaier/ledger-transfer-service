package com.springboot.accounts_service.model.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record UserLoginResponse(
        @Schema(description = "Token JWT para o header Authorization", example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.signature") String token,
        @Schema(example = "Bearer") String type,
        @Schema(description = "Validade do token em segundos", example = "3600") Long expiresIn) {
}
