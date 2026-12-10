package com.springboot.accounts_service.model.account.exception;

public class AccountAlreadyExistsException extends RuntimeException {

    public AccountAlreadyExistsException() {
        super("This user already has an account.");
    }
}
