-- One row per (user, Idempotency-Key) of a transfer that succeeded. The row is written in the
-- same database transaction as the transfer, so a failed transfer leaves no key behind.
CREATE TABLE idempotency_keys (
    user_id         UUID         NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(100) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    transaction_id  UUID         REFERENCES ledger_transactions (id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, idempotency_key)
);
