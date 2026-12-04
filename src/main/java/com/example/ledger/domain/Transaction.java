package com.example.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transactions")
public class Transaction {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, precision = 19, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(nullable = false, length = 255, updatable = false)
    private String description;

    @Column(name = "counterparty_iban", nullable = false, length = 34, updatable = false)
    private String counterpartyIban;

    @Column(name = "reversal_of", updatable = false)
    private UUID reversalOf;

    @Column(name = "idempotency_key", length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Transaction() {
    }

    public Transaction(User user, BigDecimal amount, String currency, String description,
                       String counterpartyIban, String idempotencyKey) {
        this(user, amount, currency, description, counterpartyIban, null, idempotencyKey);
    }

    private Transaction(User user, BigDecimal amount, String currency, String description,
                        String counterpartyIban, UUID reversalOf, String idempotencyKey) {
        this.id = UUID.randomUUID();
        this.user = user;
        this.amount = amount;
        this.currency = currency;
        this.description = description;
        this.counterpartyIban = counterpartyIban;
        this.reversalOf = reversalOf;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = Instant.now();
    }

    public static Transaction reversalOf(Transaction original, User owner) {
        return new Transaction(owner, original.amount, original.currency, "Reversal of " + original.id,
                original.counterpartyIban, original.id, null);
    }

    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getDescription() {
        return description;
    }

    public String getCounterpartyIban() {
        return counterpartyIban;
    }

    public UUID getReversalOf() {
        return reversalOf;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
