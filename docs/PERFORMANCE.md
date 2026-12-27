# Isolated payment benchmarks

Run from the repository root on Windows PowerShell 5.1 with JDK 21, Maven and PostgreSQL 18. The existing test profile and Flyway migrations are used. No running service is required. The performance launchers now use disposable fixtures instead of invoking the historical local-common performance action. The old k6 examples are independent and are not used by this workflow.

```powershell
.\run-baseline-tests.bat
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-performance-tests.ps1 -Poll 200
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-performance-tests.ps1 -Users 5 -Requests 5 -Rounds 1 -Poll 200 -ReceiverDelay 20 -ReceiverFailures 1 -Recovery -Mode Shared
```

The runner creates a new target/performance-GUID directory per run. It launches scripts/verify-isolated.ps1 in a separate process with the Benchmark switch. The script generates a database identity and random ports, verifies the actual data directory and PostgreSQL version, and runs only PaymentBenchmark in the local-backend benchmark Maven profile. This compiles the existing SDK sources into the test classpath. No publication, local SDK installation or Spring dependency in the SDK is needed.

The benchmark pins its JDBC connection to a fixture login and test catalog on 127.0.0.1. It refuses the normal database port and checks for a fresh wallet table. The application port is assigned by the embedded server. The receiver is loopback only and checks signed payloads before acknowledgement. No URL, database target or user credential is accepted by the launchers. Fixture logs and plans remain under target. PostgreSQL stops and its data directory is deleted in the isolation script's finally block.

## Controls

| Option | Default | Meaning |
|---|---|---|
| Users | 1,5,10 | Comma-separated virtual client counts from 1, 5, 10, 25, 50, 100, 250, 500 |
| MaxConcurrency | 10 | Hard limit on client tasks, up to 500 |
| Requests | 10 | Financial journeys per batch, at least as many as clients. Each issues multiple SDK requests |
| Rounds | 2 | Repetitions per level, 1 to 5 |
| Dataset | 1000 | Seeded payment count, also supports 10000 and 100000 |
| Warmup | 2 | Seconds of paced wallet reads before measurement |
| Duration | 60 | Maximum seconds for starting journeys per batch. In-flight work drains separately |
| Ramp | 0 | Seconds over which to stagger starts |
| Timeout | 30 | SDK request, payment observation and queue drain bounds in seconds |
| Poll | 1500 | Internal worker fixed delay in milliseconds. Webhook poll stays at 1000 |
| ErrorThreshold | 0 | Maximum percentage of failed SDK calls. Incomplete financial operations always fail |
| Mode | Opposite | Alternate directions between two funded accounts. Shared uses a single payer |
| ReceiverDelay | 0 | Simulated response delay in milliseconds, maximum 3000 |
| ReceiverFailures | 0 | Number of first responses returning 503 after receipt, up to two |
| Recovery | off | Additional same-key submission and refund races followed by expired job recovery |
| AllowHeavy | off | Required for a larger dataset, concurrency cap above ten or over 120 journeys |

The total budget is capped at 4,000 measured journeys. The test has a 45-minute ceiling and the Maven fork requests a 768 MiB heap ceiling. Avoid raising the default concurrency on resource-constrained hardware. Long runs may reach the access token lifetime or hit a drain timeout. A failure is a failed experiment. Inspect the Maven error, fixture PostgreSQL log and any partial samples. Do not use partial runs for comparisons.

## Accounting

Each iteration signs in, reads a balance, sends 0.01, submits 0.10 twice under one key, observes settlement, refunds 0.03 twice under one key, refunds the remaining 0.07, and reads payment and statement history. The login measures authentication cost. Reusable clients use the original registration tokens. Each completed journey must produce four transfers, one payment, two refunds and five internal outbox jobs. One payer subscribes to webhooks, so seven distinct events are expected for every journey originating on that side.

Every batch checks expected counts, balance deltas, two equal and opposite journal entries per operation, nonnegative balances through database constraints, reconciliation including the projection, payment/refund totals, notification presence and signed event identities. The recovery drill runs after the measured batches. It submits one payment and one partial reversal concurrently with duplicate keys, then injects expired claims within a single committed transaction.

## Output

Open index.html in the run directory. samples.json and samples.csv contain per-scenario nearest-rank latency summaries in milliseconds. config.json records the controls. Regenerate HTML and CSV using `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\generate-performance-report.ps1 -Directory .\target\performance-<run-id>`. Recovery runs also write recovery.json. Each query plan is saved as a text file.

Success and failed counts are per scenario. The remaining throughput and resource columns repeat for each operation in the same batch. Count one completion row per batch for totals. Requests include SDK status polls with retries disabled. Queue, webhook, database and completion samples are separate observations. Batch time includes ramp and queue drain, excluding post-run assertions. TPS means completed and reversed payment journeys per second. Payment completion is measured through the first successful status observation with a 100 ms polling interval. Queue latency uses database creation and publication timestamps. Webhook latency ends at the final attempt completion. Acknowledged retries contribute a single end-to-end event.

See [results](BENCHMARK_RESULTS.md), [tuning](PERFORMANCE_TUNING.md), [database evidence](DATABASE_OPTIMIZATION.md) and [scaling limits](SCALABILITY.md).
