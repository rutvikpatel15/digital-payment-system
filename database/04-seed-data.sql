-- Local main database after Flyway and DemoSeed. Reapply optional starter data only.
 DO $$ BEGIN IF current_database()<>'digital_payment_db' THEN RAISE EXCEPTION 'Select the local main database'; END IF; END $$;
 INSERT INTO wallet_schema.beneficiaries(id,owner_id,wallet_id,nickname)
 SELECT gen_random_uuid(),a.id,w.id,'Demo recipient' FROM auth_schema.accounts a
 JOIN auth_schema.accounts b ON b.email='customer2@payment.local'
 JOIN wallet_schema.wallets w ON w.owner_id=b.id
 WHERE a.email='customer1@payment.local' ON CONFLICT DO NOTHING;
 