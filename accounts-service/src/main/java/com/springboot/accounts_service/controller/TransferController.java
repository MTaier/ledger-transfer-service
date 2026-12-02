package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.account.dto.DataAccountDetails;
import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferExit;
import com.springboot.accounts_service.service.IdempotencyService;
import com.springboot.accounts_service.service.TransferService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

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
    public ResponseEntity<TransferExit> postTransfer(@RequestHeader("Idempotency-Key") UUID idempotencyKey, @RequestBody @Valid TransferEntry data, UriComponentsBuilder uriBuilder) {

        var transfer = idempotencyService.createTransfer(idempotencyKey, data);

        var uri = uriBuilder
                .path("/transfers/{id}")
                .buildAndExpand(transfer.getId())
                .toUri();

        return ResponseEntity.created(uri)
                .body(new TransferExit(transfer));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransferExit> getTransfer(@PathVariable Long id) {

        var transfer = transferService.fetchTransfer(id);

        return ResponseEntity.ok(new TransferExit(transfer));

    }


}
