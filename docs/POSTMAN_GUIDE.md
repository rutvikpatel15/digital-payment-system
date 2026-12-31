# Local Postman collection

Import [collection.json](../postman/collection.json) and [local.postman_environment.json](../postman/local.postman_environment.json). Select a fresh private copy of the environment. Set baseUrl to the printed HTTP loopback origin, including the port, without a trailing slash or /api/v1. Persistent mode defaults to http://127.0.0.1:8181. Keep credentials and tokens local. Do not sync or export a populated environment.

The collection targets the local API. Use a client with pm.execution support. In Collection Runner start at folder 01 and run through 07, in order. The final reconciliation request stops normal iteration. Standalone Send cannot advance the runner. Repeat the status request manually if necessary.

1. Registration and authentication creates a buyer and recipient. Blank email and password inputs are generated for synthetic use. The buyer refresh token rotates. Each identity opens its own wallet.
2. Deposit and transfer funds the buyer with 100 and sends 5 to the recipient. Capture the returned transactionId.
3. Payment creation sends 20 and captures paymentId. The runner polls up to 40 times with a 500 ms interval and stops on unsuccessful settlement.
4. Refunds return 3, then the remaining 17. The final payment must be REFUNDED. refundId holds the latest reversal.
5. Inspect the statement, transfers, ledger, payment history, PDF and CSV.
6. Webhook configuration is skipped with an empty webhookUrl. Leave it empty in the disposable demo. Only run against an explicitly allowlisted test receiver in a suitable test fixture. Registration returns the secret once. Rotation and replacement change it. Save each replacement privately. The final state request pauses delivery.
7. Reconciliation checks that balances match the journal.

The environment retains per-intent idempotency keys. Reuse a key only for retries of the identical operation. For another complete run reset to a fresh template, including new synthetic emails. Do not rerun registration with an existing account.

Folders 08–12 are independent manual requests. Set up the appropriate state first. Cancellation needs a pending payment. Disputes need a completed or partially refunded payment. Retry needs an enabled subscription and a dead-letter deliveryId. Administrator operations require a separate adminToken. Session revocation and password changes invalidate refresh access, so use disposable accounts. Set newPassword privately before changing a password.

The demo uses [check-api.cjs](../scripts/check-api.cjs) to compare request paths, methods, required fields, headers, response status expectations and API metadata. It also parses the environment and compiles script syntax. The checks do not execute the Postman runtime.

### Optional checkout operations

Run folder 13 selectively with a synthetic account. Read the wallet checkout first. Prepare only when the wallet is free. The preparation request creates a fresh paymentKey, so do not rerun it to retry a lost response. Restore the exact intent_id from the wallet checkout to paymentKey and match the original amount and wallets before submission. To retire an unsubmitted preparation instead, use the final DELETE with the same key. Never run the beneficiary deletion as part of a payment retry. See [conflict handling](API_GUIDE.md).
