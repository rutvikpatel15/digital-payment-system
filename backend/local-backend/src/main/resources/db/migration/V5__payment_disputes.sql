CREATE TABLE payment_schema.disputes (
   id uuid PRIMARY KEY,
   payment_id uuid NOT NULL UNIQUE REFERENCES payment_schema.payments(id),
   reason varchar(500) NOT NULL CHECK (length(trim(reason)) > 0),
   status varchar(10) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','APPROVED','REJECTED')),
   created_at timestamptz NOT NULL DEFAULT now(),
   resolved_at timestamptz,
   resolved_by uuid REFERENCES auth_schema.accounts(id),
   decision varchar(500),
   CHECK ((status='OPEN' AND resolved_at IS NULL AND resolved_by IS NULL AND decision IS NULL)
       OR (status<>'OPEN' AND resolved_at IS NOT NULL AND resolved_by IS NOT NULL AND decision IS NOT NULL))
 );
 CREATE INDEX disputes_open ON payment_schema.disputes(created_at,id) WHERE status='OPEN';
 