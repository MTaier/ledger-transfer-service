package com.springboot.accounts_service.model.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UserLoginData(

        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        @NotBlank
        String password) {
}
