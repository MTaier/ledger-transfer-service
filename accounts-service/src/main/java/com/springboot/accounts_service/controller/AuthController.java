package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.infra.security.AuthenticatedUser;
import com.springboot.accounts_service.infra.security.TokenService;
import com.springboot.accounts_service.model.user.dto.UserLoginData;
import com.springboot.accounts_service.model.user.dto.UserLoginResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;

    public AuthController(AuthenticationManager authenticationManager, TokenService tokenService) {
        this.authenticationManager = authenticationManager;
        this.tokenService = tokenService;
    }

    @PostMapping("/login")
    public ResponseEntity<UserLoginResponse> postLogin(@RequestBody @Valid UserLoginData loginData) {

        var authToken = new UsernamePasswordAuthenticationToken(loginData.email(), loginData.password());

        var authentication = authenticationManager.authenticate(authToken);

        var authenticatedUser = (AuthenticatedUser) authentication.getPrincipal();

        var token = tokenService.generateToken(authenticatedUser.getId());

        var response = new UserLoginResponse(
                token,
                "Bearer",
                TokenService.TOKEN_EXPIRATION.toSeconds()
        );

        return ResponseEntity.ok(response);
    }
}
