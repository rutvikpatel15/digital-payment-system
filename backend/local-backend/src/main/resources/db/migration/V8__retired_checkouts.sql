-- A delayed payment POST must never revive a retired key.
CREATE TABLE payment_schema.retired_checkouts (
    intent_id uuid PRIMARY KEY,
    retired_at timestamptz NOT NULL DEFAULT now()
);
