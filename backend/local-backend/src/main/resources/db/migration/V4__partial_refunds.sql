ALTER TABLE payment_schema.refunds ADD COLUMN request_key varchar(128) NOT NULL DEFAULT 'remaining';
 ALTER TABLE payment_schema.refunds ADD CONSTRAINT refund_request_unique UNIQUE(payment_id,request_key);
 ALTER TABLE payment_schema.refunds DROP CONSTRAINT refunds_payment_id_key;
 