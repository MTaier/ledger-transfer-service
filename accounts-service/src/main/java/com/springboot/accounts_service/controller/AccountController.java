package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.account.dto.DataAccountBalance;
import com.springboot.accounts_service.model.account.dto.DataAccountCreation;
import com.springboot.accounts_service.model.account.dto.DataAccountDetails;
import com.springboot.accounts_service.model.transfer.dto.DepositEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferExit;
import com.springboot.accounts_service.service.AccountService;
import com.springboot.accounts_service.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Objects;

@RestController
@RequestMapping("/accounts")
@Tag(name = "Contas", description = "Conta do usuário, saldo e depósitos")
@ApiResponse(responseCode = "401", ref = "Unauthorized")
public class AccountController {

    private final AccountService accountService;
    private final TransferService transferService;

    public AccountController(AccountService accountService, TransferService transferService) {
        this.accountService = accountService;
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Criar conta",
            description = "Cria a conta do usuário do token. Cada usuário pode ter uma conta só. O CPF é aceito com ou sem máscara e devolvido mascarado.")
    @ApiResponse(responseCode = "201", description = "Conta criada; o header Location aponta para GET /accounts/{id}")
    @ApiResponse(responseCode = "400", ref = "AccountCreationBadRequest")
    @ApiResponse(responseCode = "409", ref = "AccountCreationConflict")
    public ResponseEntity<DataAccountDetails> postAccount(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid DataAccountCreation data, UriComponentsBuilder uriBuilder) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var account = accountService.createAccount(userId, data);

        var uri = uriBuilder
                .path("/accounts/{id}")
                .buildAndExpand(account.getId())
                .toUri();

        return ResponseEntity.created(uri)
                .body(new DataAccountDetails(account));

    }

    @GetMapping("/me")
    @Operation(summary = "Consultar a própria conta",
            description = "Devolve a conta do usuário do token. É por aqui que o cliente descobre o id da própria conta.")
    @ApiResponse(responseCode = "200", description = "Conta do usuário")
    @ApiResponse(responseCode = "404", ref = "AccountNotFound")
    public ResponseEntity<DataAccountDetails> getMyAccount(@AuthenticationPrincipal Jwt jwt) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var account = accountService.fetchMyAccount(userId);

        return ResponseEntity.ok(new DataAccountDetails(account));

    }

    @GetMapping("/{id}")
    @Operation(summary = "Consultar conta",
            description = "A conta de outro usuário responde 404, como se não existisse.")
    @ApiResponse(responseCode = "200", description = "Conta encontrada")
    @ApiResponse(responseCode = "400", ref = "InvalidRequestParameter")
    @ApiResponse(responseCode = "404", ref = "AccountNotFound")
    public ResponseEntity<DataAccountDetails> getAccount(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var account = accountService.fetchAccount(userId, id);

        return ResponseEntity.ok(new DataAccountDetails(account));

    }

    @GetMapping("/{id}/balance")
    @Operation(summary = "Consultar saldo",
            description = "O saldo é a soma dos créditos menos a soma dos débitos da conta no ledger.")
    @ApiResponse(responseCode = "200", description = "Saldo da conta")
    @ApiResponse(responseCode = "400", ref = "InvalidRequestParameter")
    @ApiResponse(responseCode = "404", ref = "AccountNotFound")
    public ResponseEntity<DataAccountBalance> getAccountBalance(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var balance = accountService.getBalance(userId, id);

        return ResponseEntity.ok(new DataAccountBalance(id, balance));

    }

    @PostMapping("/{id}/deposits")
    @Operation(summary = "Depositar",
            description = "Grava uma transferência da conta caixa para a conta {id}, que precisa ser do usuário do token e estar ativa.")
    @ApiResponse(responseCode = "201", description = "Depósito feito; o header Location aponta para GET /transfers/{id}")
    @ApiResponse(responseCode = "400", ref = "InvalidData")
    @ApiResponse(responseCode = "404", ref = "AccountNotFound")
    @ApiResponse(responseCode = "422", ref = "DepositUnprocessable")
    public ResponseEntity<TransferExit> postDeposit(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id, @RequestBody @Valid DepositEntry depositData, UriComponentsBuilder uriBuilder) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var deposit = transferService.createDeposit(userId, id, depositData);

        var uri = uriBuilder
                .path("/transfers/{id}")
                .buildAndExpand(deposit.getId())
                .toUri();

        return ResponseEntity.created(uri)
                .body(new TransferExit(deposit));

    }

}
