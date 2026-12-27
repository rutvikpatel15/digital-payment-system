# Phase 6 testing strategy

1. Start with auth and payment, the largest untested modules. Exercise signed sessions, replay identity, reversal and uncertain wallet outcomes.
2. Check gateway routes and permissions, ledger mismatch, profile updates, consumer deduplication and producer recovery without live infrastructure.
3. Use fresh isolated PostgreSQL fixtures to repeat financial and webhook races. Check API contracts, SDK parsing and browser workflows separately.
4. Compare root JaCoCo counters with the baseline. Keep launchers and configuration in scope.



## Execution boundaries

| Area | Test approach | Evidence |
|---|---|---|
| Gateway | Spring Boot reactive test context and signed synthetic JWTs | Route IDs, anonymous denial and role decisions with a terminal test handler |
| Authentication | Real BCrypt and JWT codecs, mocked repositories, MockMvc | Registration, expiry, logout, invalid credentials, rotation, seed configuration and conflict responses |
| Profile | Controller and MockMvc with repository doubles | Updates, phone removal, validation and missing profiles |
| Payments | Loopback HTTP wallet, MockMvc and repository doubles | Replay, conflicting requests, amount limits, refunds and uncertain receipts |
| Ledger | Loopback HTTP wallet | Negative reconciliation recorded, missing result rejected and history ordering |
| Notifications and wallet outbox | Kafka records and a mocked send future | Duplicate suppression and interrupted publish followed by retry |
| Local and wallet databases | Temporary PostgreSQL 18, real transactions | Constraints, concurrent spending, rollback, journal balance, recovery and beneficiary ownership |
| Webhooks | Local receiver, database claims and attempt journal | Expiry, duplicate claims, out-of-order delivery, pause and key rotation |
| Independent Java client | JDK HTTP server and isolated live application | OpenAPI fields, headers, concurrency, retry, malformed responses and signed delivery |
| Browser | Vitest, jsdom, Testing Library and mocked Axios | Account forms, wallet loading, balance, history, payment, refund and failure feedback |

## Concurrency and recovery

Start competing operations at barriers and bound future waits. Opposing transfers begin with five units in each wallet. Sending one forward and two back must finish with six and four, matching ledger balances and two distinct accounts per balanced operation. Verify both rows and event history after retries. The cancellation test delays creation through a 429 response and advances the database due time only after cancellation succeeds. It checks sender state and attempt records. Receivers still own event ordering and deduplication.

Only the isolated local application and wallet module use PostgreSQL in these checks. Repository doubles cannot establish cross-process isolation, production broker behavior or distributed transaction guarantees. Repeating the full script exercises the races on a different cluster each time. Count each test once in the final result.
