CREATE TABLE transaction_schema.webhook_subscriptions (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL REFERENCES auth_schema.accounts(id),
  destination text NOT NULL CHECK (length(destination) BETWEEN 1 AND 1024),
  key_version uuid NOT NULL DEFAULT gen_random_uuid(),
  enabled boolean NOT NULL DEFAULT true,
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  UNIQUE(owner_id,destination)
);

CREATE TABLE transaction_schema.webhook_events (
  id uuid PRIMARY KEY,
  owner_id uuid NOT NULL REFERENCES auth_schema.accounts(id),
  event_type text NOT NULL CHECK (event_type IN (
    'payment.created','payment.completed','payment.failed','payment.cancelled',
    'payment.partially_refunded','payment.refunded','refund.completed','wallet.transfer.completed')),
  resource_id uuid NOT NULL,
  occurrence_id uuid NOT NULL,
  created_at timestamptz NOT NULL,
  body jsonb NOT NULL,
  UNIQUE(event_type,occurrence_id)
);

CREATE TABLE transaction_schema.webhook_deliveries (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  subscription_id uuid NOT NULL REFERENCES transaction_schema.webhook_subscriptions(id) ON DELETE CASCADE,
  event_id uuid NOT NULL REFERENCES transaction_schema.webhook_events(id),
  status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PROCESSING','RETRY','DELIVERED','DEAD_LETTER')),
  attempts integer NOT NULL DEFAULT 0 CHECK (attempts>=0),
  cycle_attempts integer NOT NULL DEFAULT 0 CHECK (cycle_attempts>=0),
  created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  due_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  claim uuid,
  lease_until timestamptz,
  CHECK ((status='PROCESSING')=(claim IS NOT NULL) AND (claim IS NULL)=(lease_until IS NULL)),
  UNIQUE(subscription_id,event_id)
);
CREATE INDEX webhook_ready ON transaction_schema.webhook_deliveries(due_at,id)
  WHERE status IN ('PENDING','RETRY');
CREATE INDEX webhook_expired ON transaction_schema.webhook_deliveries(lease_until)
  WHERE status='PROCESSING';
CREATE INDEX webhook_history ON transaction_schema.webhook_deliveries(subscription_id,created_at DESC,id);

CREATE TABLE transaction_schema.webhook_attempts (
  delivery_id uuid NOT NULL REFERENCES transaction_schema.webhook_deliveries(id) ON DELETE CASCADE,
  attempt integer NOT NULL CHECK (attempt>0),
  started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  finished_at timestamptz,
  outcome text NOT NULL DEFAULT 'PROCESSING',
  http_status integer CHECK (http_status BETWEEN 100 AND 599),
  PRIMARY KEY(delivery_id,attempt)
);

-- The logical occurrence for a partial refund is the reversal, not the payment.
CREATE FUNCTION transaction_schema.enqueue_webhook(
  wallet uuid, kind text, resource uuid, occurrence uuid, correlation uuid, details jsonb
) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
  event uuid := gen_random_uuid();
  created timestamptz := clock_timestamp();
  recipient uuid;
BEGIN
  SELECT owner_id INTO STRICT recipient FROM wallet_schema.wallets WHERE id=wallet;
  INSERT INTO transaction_schema.webhook_events
    (id,owner_id,event_type,resource_id,occurrence_id,created_at,body)
  VALUES (event,recipient,kind,resource,occurrence,created,
    jsonb_build_object('id',event,'type',kind,'version',1,'createdAt',created,
      'resourceId',resource,'correlationId',correlation,'data',details))
  ON CONFLICT(event_type,occurrence_id) DO NOTHING;
  IF FOUND THEN
    INSERT INTO transaction_schema.webhook_deliveries(subscription_id,event_id)
      SELECT id,event FROM transaction_schema.webhook_subscriptions
      WHERE owner_id=recipient AND enabled;
  END IF;
END $$;

CREATE FUNCTION transaction_schema.payment_webhooks() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  kind text;
BEGIN
  IF TG_OP='UPDATE' AND OLD.status=NEW.status THEN RETURN NEW; END IF;
  kind := CASE NEW.status
    WHEN 'PENDING' THEN 'payment.created'
    WHEN 'COMPLETED' THEN 'payment.completed'
    WHEN 'FAILED' THEN 'payment.failed'
    WHEN 'CANCELLED' THEN 'payment.cancelled'
  END;
  IF kind IS NOT NULL THEN
    PERFORM transaction_schema.enqueue_webhook(NEW.source_wallet,kind,NEW.id,NEW.id,NEW.id,
      jsonb_build_object('amount',NEW.amount,'status',NEW.status));
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER payment_webhooks AFTER INSERT OR UPDATE OF status ON payment_schema.payments
  FOR EACH ROW EXECUTE FUNCTION transaction_schema.payment_webhooks();

CREATE FUNCTION transaction_schema.refund_webhooks() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
  payment payment_schema.payments%ROWTYPE;
  total numeric;
  state text;
BEGIN
  SELECT * INTO STRICT payment FROM payment_schema.payments WHERE id=NEW.payment_id;
  SELECT sum(amount) INTO total FROM payment_schema.refunds WHERE payment_id=payment.id AND status='COMPLETED';
  state := CASE WHEN total=payment.amount THEN 'REFUNDED' ELSE 'PARTIALLY_REFUNDED' END;
  PERFORM transaction_schema.enqueue_webhook(payment.source_wallet,'refund.completed',NEW.id,NEW.id,payment.id,
    jsonb_build_object('paymentId',payment.id,'amount',NEW.amount,'status',NEW.status));
  PERFORM transaction_schema.enqueue_webhook(payment.source_wallet,'payment.'||lower(state),payment.id,NEW.id,payment.id,
    jsonb_build_object('amount',payment.amount,'refundedAmount',total,'refundId',NEW.id,'status',state));
  RETURN NEW;
END $$;
CREATE TRIGGER refund_webhooks AFTER INSERT ON payment_schema.refunds
  FOR EACH ROW WHEN (NEW.status='COMPLETED') EXECUTE FUNCTION transaction_schema.refund_webhooks();

CREATE FUNCTION transaction_schema.transfer_webhooks() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  PERFORM transaction_schema.enqueue_webhook(NEW.source_wallet,'wallet.transfer.completed',NEW.id,NEW.id,NEW.id,
    jsonb_build_object('amount',NEW.amount));
  RETURN NEW;
END $$;
CREATE TRIGGER transfer_webhooks AFTER INSERT ON transaction_schema.transfers
  FOR EACH ROW WHEN (NEW.idempotency_key LIKE 'direct-%') EXECUTE FUNCTION transaction_schema.transfer_webhooks();
