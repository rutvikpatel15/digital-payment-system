# Phase 6 coverage

Each fraction shows covered items over total items. The previous column is line coverage. The aggregate counts the eight backend modules once. Webhooks are a subset of local-backend. The independent SDK has its own report. No exclusions changed.

| Scope | Previous | Lines | Missed lines | Branches | Methods | Classes |
|---|---:|---:|---:|---:|---:|---:|
| api-gateway | 0.00% | 17/18 (94.44%) | 1 | 2/2 (100.00%) | 16/17 (94.12%) | 2/2 (100.00%) |
| auth-service | 0.00% | 53/59 (89.83%) | 6 | 22/22 (100.00%) | 39/49 (79.59%) | 11/12 (91.67%) |
| ledger-service | 0.00% | 14/19 (73.68%) | 5 | 4/4 (100.00%) | 10/19 (52.63%) | 4/6 (66.67%) |
| notification-service | 0.00% | 9/14 (64.29%) | 5 | 6/6 (100.00%) | 11/18 (61.11%) | 3/5 (60.00%) |
| payment-service | 0.00% | 51/56 (91.07%) | 5 | 31/32 (96.88%) | 32/40 (80.00%) | 7/9 (77.78%) |
| user-service | 0.00% | 13/18 (72.22%) | 5 | 2/2 (100.00%) | 16/24 (66.67%) | 5/7 (71.43%) |
| wallet-service | 93.00% | 100/102 (98.04%) | 2 | 61/74 (82.43%) | 60/67 (89.55%) | 12/12 (100.00%) |
| local-backend | 96.89% | 779/804 (96.89%) | 25 | 343/393 (87.28%) | 266/275 (96.73%) | 54/58 (93.10%) |
| Backend aggregate | 80.15% | 1036/1090 (95.05%) | 54 | 471/535 (88.04%) | 450/509 (88.41%) | 98/111 (88.29%) |
| Webhooks | 97.44% | 228/234 (97.44%) | 6 | 165/185 (89.19%) | 66/67 (98.51%) | 17/17 (100.00%) |
| SDK | 95.14% | 176/185 (95.14%) | 9 | 94/130 (72.31%) | 78/80 (97.50%) | 26/26 (100.00%) |

Phase 5 covered 872 of 1,088 backend lines, with 216 missed. The two additional executable lines are in the distributed wallet publisher. Read aggregate counters directly from JaCoCo rather than averaging percentages. Line totals can differ from sums of class counters when multiple classes share a source line.

## Remaining gaps

Launch methods, local-only shutdown signaling, unstarted security configurations, provider failures and framework-created views account for part of the remaining code. Conditional paths include uncommon wallet replay conflicts, policy guards, shutdown races and client error paths. A high line percentage can coexist with partially covered compound conditions. The table lists classes with missed lines or branches, including partially executed methods. Synthetic lambda names come from the compiler.

| Module | Class | Missed lines | Missed branches | Methods with gaps |
|---|---|---:|---:|---|
| api-gateway | ApiGatewayApplication | 1 | 0 | main |
| auth-service | SecurityConfig | 1 | 0 | lambda$security$0, lambda$security$1, lambda$security$2, lambda$security$3, security |
| auth-service | Account | 1 | 0 | constructor |
| auth-service | RefreshSession | 1 | 0 | constructor |
| auth-service | AuthServiceApplication | 2 | 0 | constructor, main |
| auth-service | AuthService | 1 | 0 | hash, lambda$refresh$2 |
| ledger-service | SecurityConfig | 2 | 0 | constructor, lambda$security$0, lambda$security$1, security |
| ledger-service | ReconciliationRun | 1 | 0 | constructor, getCheckedAt, getId |
| ledger-service | LedgerServiceApplication | 2 | 0 | constructor, main |
| notification-service | NotificationServiceApplication | 2 | 0 | constructor, main |
| notification-service | Notification | 1 | 0 | constructor |
| notification-service | SecurityConfig | 2 | 0 | constructor, lambda$security$0, lambda$security$1, security |
| payment-service | Payment | 1 | 0 | constructor |
| payment-service | SecurityConfig | 2 | 0 | constructor, lambda$security$0, lambda$security$1, security |
| payment-service | PaymentService | 0 | 1 | lambda$pay$1, refund |
| payment-service | PaymentServiceApplication | 2 | 0 | constructor, main |
| user-service | UserServiceApplication | 2 | 0 | constructor, main |
| user-service | SecurityConfig | 2 | 0 | constructor, lambda$security$0, lambda$security$1, security |
| user-service | UserProfile | 1 | 0 | constructor, getUpdatedAt |
| wallet-service | OutboxPublisher | 0 | 1 | publish |
| wallet-service | WalletController | 1 | 0 | transfer |
| wallet-service | WalletServiceApplication | 1 | 0 | main |
| wallet-service | WalletService | 0 | 12 | deposit, lambda$deposit$4, lambda$transfer$2, lambda$transfer$3, sameDeposit, transfer |
| local-backend | PaymentState | 0 | 1 | afterRefund |
| local-backend | WebhookSecurity | 2 | 8 | constructor, lambda$safe$0, mac, safe, secret |
| local-backend | WebhookSender | 1 | 3 | send |
| local-backend | WebhookSubscriptions | 0 | 3 | offset, rotate |
| local-backend | WebhookWorker | 3 | 5 | lambda$new$0, lambda$poll$1, poll, stop |
| local-backend | WebhookRetryPolicy$Result | 0 | 1 | success |
| local-backend | WalletController$ReconciliationView | 1 | 0 | constructor |
| local-backend | OperationsService | 0 | 1 | analytics |
| local-backend | LocalApplication | 2 | 5 | lambda$verifyDatabase$0, main |
| local-backend | DemoSeed | 0 | 2 | run |
| local-backend | WalletService | 3 | 10 | create, dispute, openDisputes, paymentById, requireOwner, resolve, transactions, wallet |
| local-backend | PaymentRepository | 0 | 3 | adjust, journal |
| local-backend | WalletController$PaymentView | 1 | 0 | constructor |
| local-backend | LocalEvents | 1 | 2 | close, lambda$drain$1, lambda$drain$2 |
| local-backend | WalletController$WalletView | 1 | 0 | constructor |
| local-backend | LocalShutdown | 7 | 2 | constructor, poll |
| local-backend | AuthService | 1 | 1 | changePassword, hash |
| local-backend | PaymentProcessing | 0 | 1 | refund |
| local-backend | SecurityConfiguration | 0 | 1 | jwtKey |
| local-backend | CorrelationFilter | 1 | 1 | normalize |
| local-backend | WalletController | 1 | 0 | transactions |
| SDK | WebhookVerifier | 2 | 10 | constructor, verify |
| SDK | PaymentClient$Tokens | 1 | 0 | toString |
| SDK | PaymentClient$Builder | 0 | 1 | maxRetries |
| SDK | PaymentClient | 6 | 25 | cancel, constructor, header, lambda$header$0, page, receipt, send, transactions, validateAmount |

## Report locations

Each directory contains index.html and jacoco.xml. The XML provides the root and package counters.

* D:\Rutvik\Java_Projects\digital-payment-system\backend\api-gateway\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\coverage-report\target\site\jacoco-aggregate
* D:\Rutvik\Java_Projects\digital-payment-system\backend\local-backend\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\auth-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\ledger-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\notification-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\payment-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\user-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\backend\services\wallet-service\target\site\jacoco
* D:\Rutvik\Java_Projects\digital-payment-system\payment-sdk-java\target\site\jacoco
