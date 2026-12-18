-- Accounts belong to users. EXTERNAL accounts (added with the ledger) have no owner.
ALTER TABLE accounts DROP COLUMN owner_name;
ALTER TABLE accounts ADD COLUMN user_id UUID REFERENCES users (id);
ALTER TABLE accounts ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'CUSTOMER';

ALTER TABLE accounts ADD CONSTRAINT accounts_kind_valid CHECK (kind IN ('CUSTOMER', 'EXTERNAL'));
ALTER TABLE accounts ADD CONSTRAINT accounts_customer_has_user CHECK (kind <> 'CUSTOMER' OR user_id IS NOT NULL);
ALTER TABLE accounts ADD CONSTRAINT accounts_currency_valid CHECK (currency IN ('PLN', 'EUR', 'USD'));

CREATE INDEX accounts_user_id_idx ON accounts (user_id);
