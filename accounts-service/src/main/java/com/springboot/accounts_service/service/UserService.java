package com.springboot.accounts_service.service;

import com.springboot.accounts_service.model.user.User;
import com.springboot.accounts_service.model.user.dto.UserCreationData;
import com.springboot.accounts_service.model.user.exception.EmailAlreadyExistsException;
import com.springboot.accounts_service.repository.UserRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User createUser(UserCreationData creationData) {

        if (userRepository.findByEmail(creationData.email()).isPresent()) {
            throw new EmailAlreadyExistsException();
        }

        var encodedPassword = passwordEncoder.encode(creationData.password());
        var user = new User(creationData.email(), encodedPassword);

        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            if (isEmailUniqueViolation(e)) {
                throw new EmailAlreadyExistsException();
            }
            throw e;
        }
    }

    private boolean isEmailUniqueViolation(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException cve
                && cve.getConstraintName() != null
                && cve.getConstraintName().contains("uk_users_email");
    }


}
