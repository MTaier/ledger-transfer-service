package com.springboot.accounts_service.model.transfer.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record DepositEntry(

        @NotNull
        @Positive
        @Digits(integer = 17, fraction = 2)
        @Schema(description = "Valor positivo com no máximo 2 casas decimais", example = "100.00")
        BigDecimal amount) {

}
