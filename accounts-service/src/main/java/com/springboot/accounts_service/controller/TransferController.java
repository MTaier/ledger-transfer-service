package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferExit;
import com.springboot.accounts_service.service.IdempotencyService;
import com.springboot.accounts_service.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/transfers")
public class TransferController {

    private final TransferService transferService;
    private final IdempotencyService idempotencyService;

    public TransferController(TransferService transferService, IdempotencyService idempotencyService) {
        this.transferService = transferService;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping
    public ResponseEntity<TransferExit> postTransfer(@AuthenticationPrincipal Jwt jwt, @RequestHeader("Idempotency-Key") UUID idempotencyKey, @RequestBody @Valid TransferEntry data, UriComponentsBuilder uriBuilder) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var transfer = idempotencyService.createTransfer(userId, idempotencyKey, data);

        var uri = uriBuilder
                .path("/transfers/{id}")
                .buildAndExpand(transfer.getId())
                .toUri();

        return ResponseEntity.created(uri)
                .body(new TransferExit(transfer));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransferExit> getTransfer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var transfer = transferService.fetchTransfer(userId, id);

        return ResponseEntity.ok(new TransferExit(transfer));

    }


}
