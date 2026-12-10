package com.springboot.accounts_service.infra.security.exception;

public class InvalidJwtSecretException extends RuntimeException {

    public InvalidJwtSecretException() {
        super("JWT secret must contain at least 32 bytes.");
    }
}
