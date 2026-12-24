# Local performance measurements

## Final clean reactor run, 24 December 2026

Dedicated test database on localhost port 5435. The two reactors ran sequentially. All workload assertions passed. Latencies are in milliseconds. The batch rate includes asynchronous follow-up work. These measurements describe a local demonstration, not production capacity.

|Requests|Concurrency|Mean|P50|P95|P99|Completed/s|Queue drain (ms)|Batch (ms)|Heap (bytes)|
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
|10|10|34.53|32.15|65.44|65.44|45.51|135|219|193699816|
|50|50|50.51|49.46|90.59|98.34|101.97|382|490|199406928|
|100|100|59.49|56.40|108.38|111.78|114.44|749|873|216178640|
|500|100|109.84|113.25|244.61|359.17|141.82|2903|3525|122604016|

## Release audit on PostgreSQL 18.4, port 5435

Local backend verification on 24 December 2026. All batches passed the consistency assertions. Latencies are in milliseconds. Resource contention varied between runs.

|Requests|Concurrency|Mean|P50|P95|P99|Completed/s|Queue drain (ms)|Batch (ms)|Heap (bytes)|
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
|10|10|47.52|46.88|68.85|68.85|29.51|235|338|190489696|
|50|50|104.23|108.57|156.67|160.29|77.19|470|647|196489216|
|100|100|85.89|83.48|149.43|152.00|78.94|1094|1266|211461808|
|500|100|118.69|118.61|266.90|385.84|112.02|3808|4463|117249776|

## Earlier measurements


Measured on 23 December 2026. Payment used the installed PostgreSQL 18.4 service on port 5435.

## Transaction workload

Each latency covers submission to the payment controller. Throughput includes outbox processing, balance checks and reconciliation. Each batch asserted unique IDs, final COMPLETED count, destination funds and a drained outbox. These are Spring in-process calls using PostgreSQL and a bounded pool of Java 21 virtual threads. The four-connection Hikari pool caps concurrent database access. The times include local contention and are a single run with no warm-up guarantee.

| Calls | Workers | OK | Failed | Mean ms | P50 | P95 | P99 | Ops/s | Drain ms | Batch ms | Heap bytes |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 10 | 10 | 10 | 0 | 92.06 | 85.76 | 137.80 | 137.80 | 25.98 | 208 | 384 | 180088256 |
| 50 | 50 | 50 | 0 | 85.57 | 88.43 | 150.05 | 158.49 | 69.83 | 545 | 716 | 186135600 |
| 100 | 100 | 100 | 0 | 120.59 | 119.43 | 225.03 | 233.15 | 98.48 | 768 | 1015 | 199651664 |
| 500 | 100 | 500 | 0 | 101.74 | 107.37 | 236.76 | 343.71 | 132.87 | 3177 | 3763 | 100711720 |

## HTTP reads through Vite

`GET /api/v1/wallets/{id}/reconciliation` with a registered synthetic account. Each response passed the expected payload check. The final batch ran 500 requests with at most 100 in flight.

| Requests | Concurrency | OK | Failed | Mean ms | P50 | P95 | P99 | OK/s |
|---|---|---|---|---|---|---|---|---|
| 10 | 10 | 10 | 0 | 49.77 | 47.92 | 57.71 | 57.71 | 168.72 |
| 50 | 50 | 50 | 0 | 188.12 | 198.68 | 206.31 | 206.81 | 230.96 |
| 100 | 100 | 100 | 0 | 314.13 | 326.98 | 342.35 | 346.86 | 272.54 |
| 500 | 100 | 500 | 0 | 296.54 | 295.93 | 407.41 | 469.76 | 315.26 |

Backend process measurements across the HTTP run including authentication follow. CPU seconds sum time across cores. Working set is in bytes at the end of the run. The transaction table reports end-of-batch JVM heap use.

`elapsed_ms=3138 cpu_seconds=8.141 working_set=308666368`

## Query plan experiment

The temporary 10,000-row exercise in `database/06-performance-queries.sql` took 1.447 ms before indexing and 0.242 ms after indexing for the measured SELECT. The transaction rolled back. Real business queries and cold caches can behave differently.

## Reproduction

Stop the local site before running `run-performance-tests.bat` with the dedicated test database. Maven repackages the JAR during verify. For the read workload start the demonstration site and run `node scripts/http-read-load.mjs` at the root. This creates a synthetic account. Retain the Maven output and compare throughput only across equivalent workloads.

The optional k6 scripts were syntax-checked only. They need a synthetic access token for writes. The figures above came from Java and Node.

## Regression on 24 December 2026

Same in-process workload on the dedicated test database. All four batches passed their consistency assertions. Latencies are in milliseconds.

|Requests|Concurrency|Mean|P50|P95|P99|Completed/s|Queue drain (ms)|Batch (ms)|Heap (bytes)|
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
|10|10|48.02|48.10|58.91|58.91|43.36|152|230|190031568|
|50|50|64.96|64.99|105.47|108.34|101.87|373|490|199338720|
|100|100|64.88|61.78|123.52|134.88|122.24|671|818|211908008|
|500|100|92.04|92.92|215.62|286.81|160.39|2602|3117|118801608|
