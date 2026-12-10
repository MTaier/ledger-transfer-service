package com.springboot.accounts_service.model.user.exception;

import org.springframework.security.core.userdetails.UsernameNotFoundException;

// Estende UsernameNotFoundException para o Spring Security tratar igual a senha errada
// (BadCredentialsException), sem revelar se o e-mail existe.
public class UserNotFoundException extends UsernameNotFoundException {

    public UserNotFoundException() {
        super("User not found.");
    }
}
