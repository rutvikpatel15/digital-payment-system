# Local v1 API

Open [Swagger UI](http://localhost:8181/swagger-ui/index.html) or [OpenAPI JSON](http://localhost:8181/v3/api-docs) after persistent startup. For the isolated demo use its printed origin. These contracts belong to the local backend. Distributed services differ in authentication, pagination and refund behavior.

Select Authentication, execute register or login, then paste the raw accessToken into Authorize. Registration, login and refresh are public. Refresh rotates the previous refreshToken. Logout revokes the supplied session. Bearer access tokens expire after 900 seconds. Profile, wallet and webhook actions enforce ownership. Administration routes require ADMIN. Active sessions can be listed and revoked. A password change invalidates remaining refresh sessions.

| Step | Method and route relative to /api/v1 | Important details |
|---|---|---|
| Identity | GET /auth/me | Use id as ownerId |
| Wallet | POST /wallets?ownerId=… | Idempotently opens the signed-in owner's wallet |
| Deposit | POST /wallets/{id}/deposits?amount=100 | Send Idempotency-Key |
| Transfer | POST /wallets/transfers | sourceWallet, destinationWallet, amount and a distinct key |
| Recover | GET /wallets/{id}/checkout | Owner only. Empty array or one tracked checkout |
| Prepare | PUT /payments/checkout | UUID Idempotency-Key and the same body as payment submission |
| Submit | POST /payments | Same request fields, new key. HTTP 202 means accepted |
| Observe | GET /payments/{id} | Poll while PENDING. On FAILED inspect balance and limits |
| Cancel | POST /payments/{id}/cancel | Only PENDING can be cancelled. Settlement may win |
| Refund history | GET /payments/{id}/refunds?page=0&size=5 | Payment owner or administrator. Page sizes 1–100 |
| Remove saved recipient | DELETE /beneficiaries/{id} | Recipient wallet ID. 204 on removal, 404 if absent for this owner |
| Partial refund | POST /payments/{id}/refund?amount=3 | Distinct Idempotency-Key required |
| Remaining refund | POST /payments/{id}/refund | Omit amount |
| Receipt | GET /payments/{id}/document | application/pdf |
| History | GET /transactions?walletId=…&page=0 | Array, 25 entries per page |
| Reconcile | GET /wallets/{id}/reconciliation | Check reconciled, balance and ledgerBalance |

Amounts are positive simulated INR, up to 17 integer digits and two decimals. Keep a stable key for each intent and retry the identical payload. Maximum key lengths are 255 for payment/deposit, 248 for direct transfer and 120 for partial refund. Never submit a fresh key merely because a response timed out. Transfer and payment responses use source_wallet and destination_wallet. The payment list returns an array. Pages start at zero and size ranges from 1 through 100 where exposed.

X-Correlation-ID accepts a UUID and is returned or replaced with a new UUID. Record it when investigating errors. Validation failures commonly return HTTP 400 and a JSON object with error and time. Missing credentials, access denial, missing resources and conflicts can return 401, 403, 404 and 409. Filter or framework errors may use a different body. See [usage examples](API_EXAMPLES.md), [Postman](POSTMAN_GUIDE.md) and [webhooks](WEBHOOKS.md).

## Recovering a tracked checkout

For browser recovery, read the current checkout before review. Prepare a fresh intent with a UUID header. When replacing a terminal checkout pass its intent_id as the previous query parameter. A different active intent or a stale predecessor returns 409. Preparation validates the movement and stores the intended recipient and amount without posting a debit. Existing direct POST clients can continue without preparation.

After explicit confirmation, use the identical UUID and body for POST /payments. A lost response is not evidence of failure. Read checkout again. A payment_id means poll GET /payments/{id}. PREPARED means the server has the request but no visible payment yet. Only retry on explicit action with the same key. A concurrent acceptance still replays the existing payment. PREPARED cannot be replaced by another intent. PENDING cannot be replaced until settled or cancelled. There is no automatic expiry.

To withdraw an unsubmitted preparation, send DELETE /wallets/{id}/checkout with bearer authentication and the exact intent UUID as Idempotency-Key. A 204 permanently retires that UUID. A missing or malformed header returns 400. A different owner is denied. Stale or accepted checkouts return 409. Read checkout again on conflict or response loss. Retirement and submission acquire the same transaction lock. If retirement commits first, delayed POST and PUT retries return 409. If submission commits first, retirement cannot remove the payment. V8 retains retired IDs indefinitely. Treat them as immutable references.

Refund pages contain originalAmount, totalRefunded, remainingRefundable, page, size, hasMore and refunds. Each refund carries id, payment_id, transfer_id, amount, status and created_at. Totals cover the whole payment. Pages sort newest first, then by descending UUID. Restart paging after a new refund. Refused operations return API errors without creating failed financial rows. The client must preserve a distinct key per partial refund. Omit amount to reverse the outstanding balance.
