-- One current browser checkout per source. Accepted payments retain their own permanent keys.
CREATE TABLE payment_schema.checkout_intents (
    source_wallet uuid PRIMARY KEY REFERENCES wallet_schema.wallets(id),
    intent_id uuid NOT NULL UNIQUE,
    destination_wallet uuid NOT NULL REFERENCES wallet_schema.wallets(id),
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    CHECK (source_wallet <> destination_wallet)
);
CREATE INDEX refund_history_page ON payment_schema.refunds(payment_id, created_at DESC, id DESC);
