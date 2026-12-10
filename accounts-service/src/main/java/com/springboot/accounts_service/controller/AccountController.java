package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.account.dto.DataAccountBalance;
import com.springboot.accounts_service.model.account.dto.DataAccountCreation;
import com.springboot.accounts_service.model.account.dto.DataAccountDetails;
import com.springboot.accounts_service.model.transfer.dto.DepositEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferExit;
import com.springboot.accounts_service.service.AccountService;
import com.springboot.accounts_service.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Objects;

@RestController
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;
    private final TransferService transferService;

    public AccountController(AccountService accountService, TransferService transferService) {
        this.accountService = accountService;
        this.transferService = transferService;
    }

    @PostMapping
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
    public ResponseEntity<DataAccountDetails> getMyAccount(@AuthenticationPrincipal Jwt jwt) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var account = accountService.fetchMyAccount(userId);

        return ResponseEntity.ok(new DataAccountDetails(account));

    }

    @GetMapping("/{id}")
    public ResponseEntity<DataAccountDetails> getAccount(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var account = accountService.fetchAccount(userId, id);

        return ResponseEntity.ok(new DataAccountDetails(account));

    }

    @GetMapping("/{id}/balance")
    public ResponseEntity<DataAccountBalance> getAccountBalance(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var balance = accountService.getBalance(userId, id);

        return ResponseEntity.ok(new DataAccountBalance(id, balance));

    }

    @PostMapping("/{id}/deposits")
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
