package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.user.dto.UserCreationData;
import com.springboot.accounts_service.model.user.dto.UserDetailsData;
import com.springboot.accounts_service.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
@Tag(name = "Usuários", description = "Cadastro de usuários")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    @SecurityRequirements
    @Operation(summary = "Cadastrar usuário",
            description = "Rota pública. A senha é guardada só como hash BCrypt e nunca é devolvida.")
    @ApiResponse(responseCode = "201", description = "Usuário cadastrado")
    @ApiResponse(responseCode = "400", ref = "InvalidData")
    @ApiResponse(responseCode = "409", ref = "EmailAlreadyExists")
    public ResponseEntity<UserDetailsData> postUser(@RequestBody @Valid UserCreationData data) {
        var user = userService.createUser(data);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new UserDetailsData(user));
    }
}
