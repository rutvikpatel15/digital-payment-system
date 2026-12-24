-- Connect to digital_payment_db. Read-only inspection queries.
SELECT id,owner_id,balance FROM wallet_schema.wallets ORDER BY owner_id;
SELECT id,source_wallet,destination_wallet,amount,created_at FROM transaction_schema.transfers ORDER BY created_at DESC LIMIT 50;
SELECT operation_id,sum(amount) AS net FROM transaction_schema.ledger_entries GROUP BY operation_id HAVING sum(amount)<>0;
SELECT id,status,amount,created_at FROM payment_schema.payments ORDER BY created_at DESC LIMIT 50;
