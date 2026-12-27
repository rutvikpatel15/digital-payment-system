# SOLID in the payment paths

These examples describe the local backend and SDK. They do not imply every service has been migrated to a single design.

## Single responsibility

Before Phase 5, WebhookController parsed JWTs, executed subscription SQL and mapped result sets. It now translates HTTP inputs and supplies the authenticated subject to WebhookSubscriptions. Delivery claims remain in WebhookOutbox. Changing delivery history SQL no longer changes the controller.

## Open/closed

The worker previously contained network operations, transient-status tests and delay calculations. WebhookRetryPolicy.Result now maps typed outcomes to DELIVERED, RETRY or DEAD_LETTER. A change to Retry-After handling is local to the policy. A change to the network client stays in WebhookSender. Additional outcomes still require an explicit exhaustive switch decision.

## Liskov substitution

Changed replay payloads previously raised a generic IllegalArgumentException. Movement.IdempotencyConflict is a more specific subtype that retains the same message and 400 contract. MoneyPolicy.Declined continues to satisfy IllegalStateException handlers while settlement catches only the expected financial decline. The examples concern exception contracts. There is no new hierarchy of interchangeable payment providers.

## Interface segregation

Previously the payment workflow used JDBC, security and controller DTOs in the same methods. PaymentProcessing receives a repository and takes movement data or an already locked payment. It never needs a JWT, servlet request or JDBC template. The sender consumes a claimed job, and the retry policy consumes an outcome. These smaller call surfaces do not introduce a Java interface for each class. PaymentRepository remains broader than its individual callers require.

## Dependency inversion

The former settlement and refund code issued SQL directly. PaymentProcessing now relies on repository operations such as lockFunds, post and recordRefund. Its policy decisions depend on immutable JDK data and MoneyPolicy. Constructor injection keeps the existing repository proxy, including the test spy for post-write rollback. The collaborator still depends on a concrete repository. A fully abstract persistence port would add little while there is only one local implementation.

## Evidence

[ArchitectureTest](../backend/local-backend/src/test/java/com/rutvik/payment/local/ArchitectureTest.java) checks dependency direction, package cycles, storage access and the single transfer-posting path. [PaymentPolicyTest](../backend/local-backend/src/test/java/com/rutvik/payment/local/PaymentPolicyTest.java) exercises numeric identity and refund decisions. [ContractTest](../backend/local-backend/src/test/java/com/rutvik/payment/local/ContractTest.java) covers the existing error format, trace handling and terminal topics.
