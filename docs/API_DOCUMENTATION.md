# Local REST API

See [the latest OpenAPI operation inventory](../TEST_REPORT.md) for the browser and HTTP regression results.
 
 Use http://localhost:8181/swagger-ui/index.html after startup. Register or log in with email and password. Send Authorization Bearer with the returned accessToken. Refresh rotates the opaque refreshToken. Admin URLs require ADMIN. Use Idempotency-Key for financial operations, checkout and stock reservations. Reuse the same key only with the same request. See the [local API guide](API_GUIDE.md) and [Postman workflows](POSTMAN_GUIDE.md). The inventory describes source routes. See the separate HTTP evidence below for exercised requests.
 
 | Method | Local path | Handler |
|---|---|---|
| POST | /api/v1/auth/register | AuthController |
| POST | /api/v1/auth/login | AuthController |
| POST | /api/v1/auth/refresh | AuthController |
| POST | /api/v1/auth/logout | AuthController |
| GET | /api/v1/auth/me | AuthController |
| POST | /api/v1/auth/password | AuthController |
| GET | /api/v1/auth/sessions | AuthController |
| DELETE | /api/v1/auth/sessions/{id} | AuthController |
| GET | /api/v1/admin/accounts | OperationsController |
| GET | /api/v1/admin/analytics | OperationsController |
| GET | /api/v1/admin/refunds | OperationsController |
| GET | /api/v1/admin/reconciliation | OperationsController |
| GET | /api/v1/users/{id} | ProfileController |
| PUT | /api/v1/users/{id} | ProfileController |
| GET | /api/v1/users/{id}/notifications | ProfileController |
| POST | /api/v1/wallets | WalletController |
| GET | /api/v1/wallets/{id} | WalletController |
| POST | /api/v1/wallets/{id}/deposits | WalletController |
| POST | /api/v1/wallets/transfers | WalletController |
| GET | /api/v1/wallets/{id}/transfers | WalletController |
| GET | /api/v1/wallets/{id}/reconciliation | WalletController |
| POST | /api/v1/payments | WalletController |
| POST | /api/v1/payments/{id}/cancel | WalletController |
| GET | /api/v1/wallets/{id}/ledger | WalletController |
| GET | /api/v1/beneficiaries | WalletController |
| POST | /api/v1/beneficiaries | WalletController |
| GET | /api/v1/payments/{id} | WalletController |
| POST | /api/v1/payments/{id}/refund | WalletController |
| GET | /api/v1/payments | WalletController |
| GET | /api/v1/admin/queue | WalletController |
| GET | /api/v1/admin/overview | WalletController |
| GET | /api/v1/payments/{id}/document | WalletController |
| GET | /api/v1/transactions | WalletController |
| GET | /api/v1/wallets/{id}/export | WalletController |

The refund operation accepts an optional amount query parameter. For a partial refund send a distinct Idempotency-Key per request and reuse it on retries. Omitting amount requests the entire outstanding balance. The payment lock serializes reversals.

## Additional local routes

| Method | Path | Controller |
|---|---|---|
| POST | /api/v1/payments/{id}/dispute | WalletController |
 | GET | /api/v1/payments/{id}/dispute | WalletController |
 | GET | /api/v1/admin/disputes | WalletController |
 | POST | /api/v1/admin/disputes/{id}/resolve | WalletController |

Submit {"reason":"Duplicate debit"} for a payment. Resolve with the dispute UUID and {"approve":true,"decision":"Approved after review"}. The admin list accepts a zero-based page parameter and returns at most 50 open cases.

## HTTP evidence from the synthetic journey

Payment used the installed PostgreSQL 18.4 service on port 5435.

A simulated deposit of INR 25 funded a payment of INR 10. Two POSTs with the same key returned one payment ID. The HTTP check waited for COMPLETED, verified INR 15 remaining, downloaded a PDF and CSV, repeated a partial refund with the same key and refunded the remainder. After restart PostgreSQL showed REFUNDED, INR 25 available, INR 10 refunded and zero net movement across the original ledger pair.

Daily spend is read after both wallet locks. A beneficiary points to a wallet. Reversals need recipient funds. A pending cancellation can race with settlement, so callers must re-read the payment.

| HTTP | Method | Path under /api/v1 |
|---|---|---|
| 200 | GET | /auth/me |
| 200 | GET | /beneficiaries |
| 200 | GET | /payments/{id} |
| 200 | GET | /payments/{id}/document |
| 200 | GET | /transactions |
| 200 | GET | /wallets/{id} |
| 200 | GET | /wallets/{id}/export |
| 200 | GET | /wallets/{id}/ledger |
| 200 | GET | /wallets/{id}/reconciliation |
| 200 | POST | /auth/login |
| 200 | POST | /auth/logout |
| 200 | POST | /auth/refresh |
| 200 | POST | /auth/register |
| 200 | POST | /beneficiaries |
| 200 | POST | /payments/{id}/refund |
| 200 | POST | /wallets |
| 200 | POST | /wallets/{id}/deposits |
| 202 | POST | /payments |
| 401 | POST | /auth/refresh |
| 403 | GET | /admin/queue |

The client script strips query values from this trace. HTTP 401 after logout and HTTP 403 on a customer request to the admin queue are expected assertions. Run `node scripts/http-journey.mjs` only against a local demonstration dataset. It creates synthetic accounts and retains their transaction records.
