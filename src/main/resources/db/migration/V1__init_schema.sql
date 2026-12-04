CREATE TABLE users (
    id            UUID         PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_users_username UNIQUE (username)
);

CREATE TABLE transactions (
    id                UUID           PRIMARY KEY,
    user_id           UUID           NOT NULL REFERENCES users (id),
    amount            NUMERIC(19, 2) NOT NULL,
    currency          VARCHAR(3)     NOT NULL,
    description       VARCHAR(255)   NOT NULL,
    counterparty_iban VARCHAR(34)    NOT NULL,
    reversal_of       UUID           REFERENCES transactions (id),
    idempotency_key   VARCHAR(64),
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_transactions_amount_positive CHECK (amount > 0)
);

CREATE INDEX idx_transactions_user_created ON transactions (user_id, created_at DESC);

CREATE UNIQUE INDEX uq_transactions_user_idem ON transactions (user_id, idempotency_key);

CREATE UNIQUE INDEX uq_transactions_reversal_of ON transactions (reversal_of);
