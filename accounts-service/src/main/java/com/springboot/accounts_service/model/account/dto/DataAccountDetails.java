package com.springboot.accounts_service.model.account.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.springboot.accounts_service.model.account.Account;

public record DataAccountDetails(
        @Schema(example = "1") Long id,
        @Schema(example = "John Doe") String ownerName,
        @Schema(description = "CPF mascarado", example = "***.612.760-**") String document) {

    public DataAccountDetails(Account account) {
        this(account.getId(), account.getOwnerName(), maskDocument(account.getDocument()));
    }

    private static String maskDocument(String document) {
        return "***." + document.substring(3, 6)
                + "." + document.substring(6, 9)
                + "-**";
    }

}
