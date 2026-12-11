package com.springboot.accounts_service.model.account.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

public record DataAccountBalance(
        @Schema(example = "1") Long accountId,
        @Schema(description = "Créditos menos débitos no ledger", example = "150.00") BigDecimal balance) {
}
