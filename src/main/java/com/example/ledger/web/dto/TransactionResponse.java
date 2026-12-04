package com.example.ledger.web.dto;

import com.example.ledger.domain.Transaction;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionResponse(
        UUID id,
        BigDecimal amount,
        String currency,
        String description,
        String counterpartyIban,
        @Schema(description = "Set when this transaction is a reversal: the id of the transaction it reverses")
        UUID reversalOf,
        @Schema(description = "Set when this transaction has been reversed: the id of its reversal")
        UUID reversedBy,
        Instant createdAt) {

    public static TransactionResponse from(Transaction t, UUID reversedBy) {
        return new TransactionResponse(t.getId(), t.getAmount(), t.getCurrency(), t.getDescription(),
                t.getCounterpartyIban(), t.getReversalOf(), reversedBy, t.getCreatedAt());
    }
}
