# How a simulated payment moves through the system

The [overview](../README.md#architecture) shows the running system. The diagrams below separate the Windows application from the optional service modules. Arrows show calls or data dependencies unless marked otherwise.

## Local backend

~~~mermaid
flowchart LR
  HTTP --> CorrelationFilter --> SecurityConfiguration
  SecurityConfiguration --> AuthController --> AuthService
  SecurityConfiguration --> WalletController --> WalletService
  WalletService --> PaymentProcessing
  WalletService --> PaymentRepository --> PG[(PostgreSQL)]
  AuthService --> PG
  LocalEvents --> WalletService
  LocalEvents --> PG
  WebhookWorker --> PG
  WebhookWorker --> WebhookSender
~~~

## Distributed modules

~~~mermaid
flowchart TD
  Client --> api-gateway
  subgraph Services[Separate Maven services]
    auth-service
    user-service
    wallet-service
    payment-service
    ledger-service
    notification-service
  end
  api-gateway --> Services
  payment-service --> wallet-service
  wallet-service --> Kafka
  Kafka --> notification-service
~~~

This is a module view. Do not infer gateway access to every operation or end-to-end test coverage. Restrict direct service ports. See [architecture decisions](ARCHITECTURE_DECISIONS.md).

## Asynchronous checkout

~~~mermaid
sequenceDiagram
  participant C as PaymentClient
  participant W as WalletService
  participant D as PostgreSQL
  participant L as LocalEvents
  C->>W: POST /payments with key
  W->>D: Commit PENDING and payment.request together
  W-->>C: 202 with payment ID
  L->>D: Claim job with expiring lease
  L->>W: settle(paymentId)
  W->>D: Lock payment and ordered wallets
  alt Funds and limits allow
    W->>D: Post transfer, ledger and COMPLETED
  else Policy rejects
    W->>D: Record FAILED
  end
  C->>W: GET /payments/{id}
  W-->>C: Current status
~~~

An exception can roll back processing and leave work eligible for retry. A business rejection is a payment outcome. See [concurrency](CONCURRENCY.md).

## Payment states

~~~mermaid
stateDiagram-v2
  [*] --> PENDING
  PENDING --> CANCELLED: cancel wins lock
  PENDING --> FAILED: rejected
  PENDING --> COMPLETED: settled
  COMPLETED --> PARTIALLY_REFUNDED: partial
  COMPLETED --> REFUNDED: full
  PARTIALLY_REFUNDED --> PARTIALLY_REFUNDED: more partial
  PARTIALLY_REFUNDED --> REFUNDED: remaining amount
~~~

A dispute has its own record. Refunds reverse funds through a new transfer. The recipient must still have sufficient funds.

## Double-entry transfer

~~~mermaid
flowchart LR
  subgraph T[One posting transaction]
    X[Transfer of INR 10] --> A[Source ledger minus 10]
    X --> B[Destination ledger plus 10]
    A --> S[Source balance falls by 10]
    B --> D[Destination balance rises by 10]
  end
  A --> Z[Net change zero]
  B --> Z
~~~

## Two writers, opposite directions

~~~mermaid
sequenceDiagram
  participant A as A to B
  participant D as PostgreSQL
  participant B as B to A
  A->>D: Lock lower Java UUID then higher
  B->>D: Request same first lock and wait
  A->>D: Check funds and daily spend, post, commit
  D-->>B: Grant lock
  B->>D: Lock second wallet and read current spend
  B->>D: Apply policy against new balances
~~~

Both writers use FOR NO KEY UPDATE. The next statement gets a fresh READ COMMITTED snapshot. See [lock diagnosis](DATABASE_OPTIMIZATION.md).

## Transactional outbox

~~~mermaid
flowchart LR
  subgraph Submit[Submission transaction]
    P[Payment] --- E[outbox_events]
  end
  E -->|after commit| L[LocalEvents]
  L --> C[Claim token and 45 second lease]
  C --> S[Check claim and settle payment.request]
  S --> A[Publish Delivered event]
  C -->|lease expires| L
  S -->|processing error| R[Retry or dead letter]
~~~

## Signed delivery and recovery

~~~mermaid
flowchart TD
  WebhookOutbox --> E[webhook_events]
  E --> D[webhook_deliveries per matching subscription]
  D --> WebhookWorker --> WebhookSender --> R{HTTP outcome}
  R -->|success| Done[Delivered]
  R -->|retryable| B{Attempts left}
  B -->|yes| J[Exponential backoff with jitter]
  J --> D
  B -->|no| Dead[Dead letter]
  R -->|permanent failure| Dead
  Dead -->|manual recovery| D
  WebhookWorker --> H[webhook_attempts]
~~~

The retry policy considers HTTP 408, 429, server errors, network failures and timeouts. Receivers should deduplicate verified event IDs. See [recovery](WEBHOOK_RECOVERY.md).

## Authentication

~~~mermaid
sequenceDiagram
  participant U as Client
  participant A as AuthService
  participant D as PostgreSQL
  U->>A: Register or log in
  A->>D: Create refresh session
  A-->>U: Access JWT and refresh token
  U->>A: Refresh
  A->>D: Rotate refresh token
  A-->>U: New token pair
  U->>A: Logout
  A->>D: Revoke session
~~~

Protected requests pass through Spring Security. Revoking refresh access and expiry of an already issued JWT are distinct.

## Selected foreign keys

~~~mermaid
erDiagram
  accounts ||--o{ refresh_sessions : has
  accounts ||--o| wallets : owns
  wallets ||--o{ transfers : sends
  wallets ||--o{ transfers : receives
  wallets ||--o{ ledger_entries : records
  wallets ||--o{ payments : funds
  accounts ||--o{ webhook_subscriptions : configures
  accounts ||--o{ webhook_events : owns
  webhook_events ||--o{ webhook_deliveries : generates
  webhook_subscriptions ||--o{ webhook_deliveries : receives
  webhook_deliveries ||--o{ webhook_attempts : tracks
~~~

Schema prefixes omitted. See the [Flyway migrations](../backend/local-backend/src/main/resources/db/migration) for constraints and [design patterns](DESIGN_PATTERNS.md) for implementation choices.
