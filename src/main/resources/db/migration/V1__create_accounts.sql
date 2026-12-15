CREATE TABLE accounts (
    id          UUID PRIMARY KEY,
    owner_name  VARCHAR(255) NOT NULL,
    currency    CHAR(3)      NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
