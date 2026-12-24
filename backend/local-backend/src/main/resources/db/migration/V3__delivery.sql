ALTER TABLE transaction_schema.outbox_events
  ADD COLUMN status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','PROCESSING','SUCCESS','RETRY','FAILED','DEAD_LETTER')),
  ADD COLUMN available_at timestamptz NOT NULL DEFAULT now(),
  ADD COLUMN retry_count integer NOT NULL DEFAULT 0,
  ADD COLUMN claim_token uuid, ADD COLUMN lease_expires_at timestamptz,
  ADD COLUMN processing_started_at timestamptz, ADD COLUMN error_message text;
 UPDATE transaction_schema.outbox_events SET status='SUCCESS' WHERE published_at IS NOT NULL;
 CREATE INDEX ix_ready ON transaction_schema.outbox_events(status,available_at);
 CREATE INDEX ix_inbox ON notification_schema.notifications(owner_id,delivered_at DESC);
 CREATE UNIQUE INDEX ix_payment_transfer ON payment_schema.payments(transfer_id);
 CREATE FUNCTION transaction_schema.reject_edit() RETURNS trigger LANGUAGE plpgsql AS $$
 BEGIN RAISE EXCEPTION 'Append reversals instead'; END $$;
 CREATE TRIGGER immutable BEFORE UPDATE OR DELETE ON transaction_schema.ledger_entries
  FOR EACH ROW EXECUTE FUNCTION transaction_schema.reject_edit();
 CREATE INDEX ix_incoming ON transaction_schema.transfers(destination_wallet,created_at DESC);
 UPDATE transaction_schema.outbox_events e SET payload=jsonb_set(payload,'{ownerId}',to_jsonb(w.owner_id))
 FROM wallet_schema.wallets w WHERE e.payload->>'ownerId'=w.id::text AND published_at IS NULL;
 
 CREATE FUNCTION transaction_schema.audit_status() RETURNS trigger LANGUAGE plpgsql AS $$
 BEGIN
  INSERT INTO transaction_schema.audit_logs(id,action,resource_id,details)
  VALUES(gen_random_uuid(),TG_TABLE_NAME || '.' || NEW.status,NEW.id,jsonb_build_object('amount',NEW.amount));
  RETURN NEW;
 END $$;
 CREATE TRIGGER record_status AFTER INSERT OR UPDATE OF status ON payment_schema.payments
  FOR EACH ROW EXECUTE FUNCTION transaction_schema.audit_status();
 