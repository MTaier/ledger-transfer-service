package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.user.dto.UserCreationData;
import com.springboot.accounts_service.model.user.dto.UserDetailsData;
import com.springboot.accounts_service.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<UserDetailsData> postUser(@RequestBody @Valid UserCreationData data) {
        var user = userService.createUser(data);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new UserDetailsData(user));
    }


}
