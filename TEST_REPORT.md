# Local verification on 24 December 2026

Both the local-backend reactor and full Maven build passed with Java 21 and cached dependencies. The frontend production build, TypeScript checks (tsc --noEmit) and Vitest passed. 39 Java tests and 12 frontend tests passed. One optional container test was skipped. JaCoCo measured 95.28% line and 81.82% branch coverage for local-backend. Counts exclude repeated runs. The additional unused-local and unused-parameter TypeScript checks passed.

PostgreSQL 18.4 accepted both application and test credentials at localhost port 5435. The test profile used the dedicated test database. Flyway logged a compatibility warning because this database version is newer than its tested versions.

## End-to-end checks

Verified distinct sender and receiver accounts, paired ledger amounts, duplicate payment replay, transaction filtering, a rejected dispute, partial and full refunds, receipt PDF and CSV export. A nonexistent recipient returned the expected HTTP 404 and a readable message.

WebKit exercised synthetic registration, profile changes, admin authentication, dashboard charts and logout. Screenshots at 1440, 820 and 390 CSS pixels showed no horizontal overflow. Follow-up checks passed at 360, 768 and 1366 pixels, including navigation, login validation and sign-out. Chrome failed to start its GPU process in the restricted environment. Hosted GitHub Actions have not run.

## API evidence

The running application exposed 38 method and path combinations under /api/v1. The HTTP journey and WebKit recorded successful responses for 34 of them. Transactional MockMvc tests exercised the remaining 4 through Spring Security and PostgreSQL. MockMvc uses the servlet stack without a running network server. The labels identify the strongest evidence collected for each operation, not exhaustive branch coverage.

| Method | Route | Evidence |
|---|---|---|
| GET | `/api/v1/admin/accounts` | Live HTTP |
| GET | `/api/v1/admin/analytics` | Live HTTP |
| GET | `/api/v1/admin/disputes` | Live HTTP |
| POST | `/api/v1/admin/disputes/{id}/resolve` | Live HTTP |
| GET | `/api/v1/admin/overview` | Live HTTP |
| GET | `/api/v1/admin/queue` | Live HTTP |
| GET | `/api/v1/admin/reconciliation` | Live HTTP |
| GET | `/api/v1/admin/refunds` | Live HTTP |
| POST | `/api/v1/auth/login` | Live HTTP |
| POST | `/api/v1/auth/logout` | Live HTTP |
| GET | `/api/v1/auth/me` | Live HTTP |
| POST | `/api/v1/auth/password` | MockMvc |
| POST | `/api/v1/auth/refresh` | Live HTTP |
| POST | `/api/v1/auth/register` | Live HTTP |
| GET | `/api/v1/auth/sessions` | Live HTTP |
| DELETE | `/api/v1/auth/sessions/{id}` | MockMvc |
| POST | `/api/v1/beneficiaries` | Live HTTP |
| GET | `/api/v1/beneficiaries` | Live HTTP |
| GET | `/api/v1/payments` | Live HTTP |
| POST | `/api/v1/payments` | Live HTTP |
| GET | `/api/v1/payments/{id}` | Live HTTP |
| POST | `/api/v1/payments/{id}/cancel` | MockMvc |
| POST | `/api/v1/payments/{id}/dispute` | Live HTTP |
| GET | `/api/v1/payments/{id}/dispute` | Live HTTP |
| GET | `/api/v1/payments/{id}/document` | Live HTTP |
| POST | `/api/v1/payments/{id}/refund` | Live HTTP |
| GET | `/api/v1/transactions` | Live HTTP |
| PUT | `/api/v1/users/{id}` | Live HTTP |
| GET | `/api/v1/users/{id}` | Live HTTP |
| GET | `/api/v1/users/{id}/notifications` | Live HTTP |
| POST | `/api/v1/wallets` | Live HTTP |
| POST | `/api/v1/wallets/transfers` | MockMvc |
| GET | `/api/v1/wallets/{id}` | Live HTTP |
| POST | `/api/v1/wallets/{id}/deposits` | Live HTTP |
| GET | `/api/v1/wallets/{id}/export` | Live HTTP |
| GET | `/api/v1/wallets/{id}/ledger` | Live HTTP |
| GET | `/api/v1/wallets/{id}/reconciliation` | Live HTTP |
| GET | `/api/v1/wallets/{id}/transfers` | Live HTTP |
