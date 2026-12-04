package com.example.ledger.web.dto;

import com.example.ledger.service.ValidationService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateTransactionRequest(
        @Schema(example = "10.00")
        @NotNull
        @DecimalMin(value = "0.00", inclusive = false, message = "must be greater than 0")
        @DecimalMax(value = ValidationService.MAX_AMOUNT, message = "exceeds maximum allowed amount")
        @Digits(integer = 12, fraction = ValidationService.MAX_AMOUNT_DECIMALS,
                message = "must have at most 12 integer and 2 fraction digits")
        BigDecimal amount,

        @Schema(example = "JOR")
        @NotBlank
        String currency,

        @Schema(example = "e-Invoice 2026-12-001")
        @NotBlank @Size(max = 255)
        String description,

        @Schema(example = "JO89370400440532013000")
        @NotBlank
        String counterpartyIban) {

    public CreateTransactionRequest {
        if (counterpartyIban != null) {
            counterpartyIban = counterpartyIban.trim().replace(" ", "").toUpperCase();
        }
        if (description != null) {
            description = description.strip();
        }
    }
}
