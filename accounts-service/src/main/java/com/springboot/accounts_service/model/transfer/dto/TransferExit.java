package com.springboot.accounts_service.model.transfer.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.springboot.accounts_service.model.transfer.Transfer;
import com.springboot.accounts_service.model.transfer.TransferStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransferExit(
        @Schema(example = "1") Long id,
        @Schema(example = "1") Long fromAccountId,
        @Schema(example = "2") Long toAccountId,
        @Schema(example = "100.00") BigDecimal amount,
        @Schema(example = "COMPLETED") TransferStatus status,
        @Schema(example = "2026-12-10T20:00:00") LocalDateTime createdAt) {

    public TransferExit(Transfer transfer) {
        this(transfer.getId(), transfer.getFromAccountId(), transfer.getToAccountId(), transfer.getAmount(), transfer.getStatus(), transfer.getCreatedAt());
    }
}
