package com.springboot.accounts_service.model.user.exception;

public class EmailAlreadyExistsException extends RuntimeException {

    public EmailAlreadyExistsException() {
        super("A user with this email address already exists.");
    }
}
