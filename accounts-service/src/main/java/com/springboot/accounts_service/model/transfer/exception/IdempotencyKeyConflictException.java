package com.springboot.accounts_service.model.transfer.exception;

public class IdempotencyKeyConflictException extends RuntimeException {
    public IdempotencyKeyConflictException() {
        super("The Idempotency-Key has already been used with a different request.");
    }
}
