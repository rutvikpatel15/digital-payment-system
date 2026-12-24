# Delivery and recovery

LocalEvents.deliver dispatches two worker tasks by default, configurable through jobs.workers (1 to 3) and jobs.batch (1 to 100). Hikari limits the process to four connections. An UPDATE selects an eligible row with FOR UPDATE SKIP LOCKED, writes a random claim token and starts a 45-second lease. The handler locks the row again and checks the claim token and lease deadline inside the transaction covering the business effect, inbox insert and SUCCESS marker. A crash before commit leaves a lease that another poll can reclaim.
 
 A runtime failure schedules exponential backoff plus zero to three seconds of jitter. Attempt six moves the row to DEAD_LETTER. Inspect the admin queue and error_message before intervening. Successful rows age out after 30 days. Repeated delivery is possible. The unique notification event key and business record state protect repeat effects. A permanently failed notification needs manual review.

## Delivery state machine

~~~mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> PROCESSING: claim
    PROCESSING --> PROCESSING: reclaim expired lease
    PROCESSING --> RETRY: failure before sixth attempt
    RETRY --> PROCESSING: available_at reached
    PROCESSING --> DEAD_LETTER: sixth failure
    PROCESSING --> SUCCESS: transaction commits
~~~

The handler rechecks the token and unexpired lease under a row lock. Failure updates also require a live matching claim. Delivery is at least once. The test creates a malformed synthetic event, checks six retries or terminal transitions, repairs its payload explicitly and verifies a single notification. A real dead letter requires investigation before replay.
