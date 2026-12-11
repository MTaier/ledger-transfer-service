package com.springboot.accounts_service.controller;

import com.springboot.accounts_service.model.transfer.dto.TransferEntry;
import com.springboot.accounts_service.model.transfer.dto.TransferExit;
import com.springboot.accounts_service.service.IdempotencyService;
import com.springboot.accounts_service.service.TransferService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
@Tag(name = "Transferências", description = "Transferências entre contas")
@ApiResponse(responseCode = "401", ref = "Unauthorized")
public class TransferController {

    private final TransferService transferService;
    private final IdempotencyService idempotencyService;

    public TransferController(TransferService transferService, IdempotencyService idempotencyService) {
        this.transferService = transferService;
        this.idempotencyService = idempotencyService;
    }

    @PostMapping
    @Operation(summary = "Criar transferência",
            description = """
                    A origem precisa ser a conta do usuário do token; o destino pode ser a conta de qualquer cliente. \
                    A repetição com a mesma Idempotency-Key e o mesmo corpo devolve a transferência original, \
                    sem transferir de novo.""")
    @ApiResponse(responseCode = "201", description = "Transferência criada, ou a original numa repetição; o header Location aponta para GET /transfers/{id}")
    @ApiResponse(responseCode = "400", ref = "TransferBadRequest")
    @ApiResponse(responseCode = "404", ref = "TransferAccountNotFound")
    @ApiResponse(responseCode = "409", ref = "AccountTemporarilyUnavailable")
    @ApiResponse(responseCode = "422", ref = "TransferUnprocessable")
    public ResponseEntity<TransferExit> postTransfer(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(in = ParameterIn.HEADER, name = "Idempotency-Key", required = true,
                    description = "UUID gerado pelo cliente, um por transferência. Repita a mesma chave para tentar de novo sem transferir duas vezes.",
                    example = "3f2b8c1e-7a4d-4e5f-9b6a-1c2d3e4f5a6b")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid TransferEntry data,
            UriComponentsBuilder uriBuilder) {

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
    @Operation(summary = "Consultar transferência",
            description = "Só o dono da conta de origem ou da conta de destino enxerga a transferência; para os demais, a resposta é 404.")
    @ApiResponse(responseCode = "200", description = "Transferência encontrada")
    @ApiResponse(responseCode = "400", ref = "InvalidRequestParameter")
    @ApiResponse(responseCode = "404", ref = "TransferNotFound")
    public ResponseEntity<TransferExit> getTransfer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {

        var userId = Long.parseLong(Objects.requireNonNull(jwt.getSubject()));

        var transfer = transferService.fetchTransfer(userId, id);

        return ResponseEntity.ok(new TransferExit(transfer));

    }
}
