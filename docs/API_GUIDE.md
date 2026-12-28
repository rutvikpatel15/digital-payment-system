# Local v1 API

Open [Swagger UI](http://localhost:8181/swagger-ui/index.html) or [OpenAPI JSON](http://localhost:8181/v3/api-docs) after persistent startup. For the isolated demo use its printed origin. These contracts belong to the local backend. Distributed services differ in authentication, pagination and refund behavior.

Select Authentication, execute register or login, then paste the raw accessToken into Authorize. Registration, login and refresh are public. Refresh rotates the previous refreshToken. Logout revokes the supplied session. Bearer access tokens expire after 900 seconds. Profile, wallet and webhook actions enforce ownership. Administration routes require ADMIN. Active sessions can be listed and revoked. A password change invalidates remaining refresh sessions.

| Step | Method and route relative to /api/v1 | Important details |
|---|---|---|
| Identity | GET /auth/me | Use id as ownerId |
| Wallet | POST /wallets?ownerId=… | Idempotently opens the signed-in owner's wallet |
| Deposit | POST /wallets/{id}/deposits?amount=100 | Send Idempotency-Key |
| Transfer | POST /wallets/transfers | sourceWallet, destinationWallet, amount and a distinct key |
| Submit | POST /payments | Same request fields, new key. HTTP 202 means accepted |
| Observe | GET /payments/{id} | Poll while PENDING. On FAILED inspect balance and limits |
| Cancel | POST /payments/{id}/cancel | Only PENDING can be cancelled. Settlement may win |
| Partial refund | POST /payments/{id}/refund?amount=3 | Distinct Idempotency-Key required |
| Remaining refund | POST /payments/{id}/refund | Omit amount |
| Receipt | GET /payments/{id}/document | application/pdf |
| History | GET /transactions?walletId=…&page=0 | Array, 25 entries per page |
| Reconcile | GET /wallets/{id}/reconciliation | Check reconciled, balance and ledgerBalance |

Amounts are positive simulated INR, up to 17 integer digits and two decimals. Keep a stable key for each intent and retry the identical payload. Maximum key lengths are 255 for payment/deposit, 248 for direct transfer and 120 for partial refund. Never submit a fresh key merely because a response timed out. Transfer and payment responses use source_wallet and destination_wallet. The payment list returns an array. Pages start at zero and size ranges from 1 through 100 where exposed.

X-Correlation-ID accepts a UUID and is returned or replaced with a new UUID. Record it when investigating errors. Validation failures commonly return HTTP 400 and a JSON object with error and time. Missing credentials, access denial, missing resources and conflicts can return 401, 403, 404 and 409. Filter or framework errors may use a different body. See [usage examples](API_EXAMPLES.md), [Postman](POSTMAN_GUIDE.md) and [webhooks](WEBHOOKS.md).
