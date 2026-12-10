package com.springboot.accounts_service.model.user.dto;

public record UserLoginResponse(String token, String type, Long expiresIn) {
}
