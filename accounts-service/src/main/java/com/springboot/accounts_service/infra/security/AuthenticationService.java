package com.springboot.accounts_service.infra.security;

import com.springboot.accounts_service.model.user.User;
import com.springboot.accounts_service.model.user.exception.UserNotFoundException;
import com.springboot.accounts_service.repository.UserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Service;

@Service
public class AuthenticationService implements UserDetailsService {

    private final UserRepository userRepository;

    public AuthenticationService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {

        User user = userRepository.findByEmail(username)
                .orElseThrow(UserNotFoundException::new);

        return new AuthenticatedUser(
                user.getId(),
                user.getEmail(),
                user.getHashPassword()
        );
    }
}
