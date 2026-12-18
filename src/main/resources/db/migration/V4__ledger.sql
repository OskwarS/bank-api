-- Double-entry ledger. A balance is never stored: it is SUM(amount_minor) of an account's entries.
-- Every transaction's entries sum to zero (enforced by the services that post them).

CREATE TABLE ledger_transactions (
    id          UUID PRIMARY KEY,
    type        VARCHAR(10) NOT NULL CHECK (type IN ('DEPOSIT', 'TRANSFER')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE ledger_entries (
    id              BIGSERIAL PRIMARY KEY,
    transaction_id  UUID        NOT NULL REFERENCES ledger_transactions (id),
    account_id      UUID        NOT NULL REFERENCES accounts (id),
    amount_minor    BIGINT      NOT NULL CHECK (amount_minor <> 0),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ledger_entries_account_idx ON ledger_entries (account_id, created_at DESC, id DESC);
CREATE INDEX ledger_entries_transaction_idx ON ledger_entries (transaction_id);

-- One EXTERNAL account per currency: the counterparty of deposits (money entering the bank).
CREATE UNIQUE INDEX accounts_one_external_per_currency ON accounts (currency) WHERE kind = 'EXTERNAL';

INSERT INTO accounts (id, user_id, currency, kind) VALUES
    ('00000000-0000-0000-0000-000000000001', NULL, 'PLN', 'EXTERNAL'),
    ('00000000-0000-0000-0000-000000000002', NULL, 'EUR', 'EXTERNAL'),
    ('00000000-0000-0000-0000-000000000003', NULL, 'USD', 'EXTERNAL');
