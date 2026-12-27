# Performance tuning decisions

## Scheduling

The default internal polling delay is 1,500 ms. At one client, queue p95 was 1,444–1,478 ms and observed payment completion p95 was 1,442–1,446 ms. The 200 ms experiment brought these ranges to 198–207 ms and 260–264 ms. The shorter interval increases idle wakeups. The fixed-delay scheduler waits for the worker batch to finish, so the delay alone does not bound latency.

At ten clients the faster configuration improved throughput from 2.20–2.23 to 3.36–3.39 completed journeys per second. It also increased acceptance p95 from 18.77–22.02 to 39.46–42.04 ms and average process CPU from 0.85–0.89 to 2.41–2.67 cores. At five clients webhook p95 reached 2.20 seconds with faster settlement. Keep 200 ms as an explicit benchmark option. A universal default change would need a longer mixed workload including idle periods.

## Database and JVM

HikariCP has four connections with one minimum idle and a five-second acquisition timeout. At ten clients the samples reached four active connections and eight waiting threads in both configurations. Peak PostgreSQL lock waiters reached one at the default interval and three at 200 ms at this level. Spring transaction p95 at ten clients rose from 77.75–86.70 ms to 148.91–191.53 ms. The listener measures successful Spring-managed transactions from after begin through commit, including authentication and worker activity. It excludes standalone JDBC reads and connection acquisition. A separate observer samples PostgreSQL every 50 ms. Transient waits can escape sampling.

The benchmark samples Hikari, JVM heap and live platform threads every 20 ms. Across both comparisons sampled peak heap was 75–81 MiB and peak platform thread counts ranged from 52 to 83. GC collection time deltas were 2–20 ms per batch. CPU includes the SDK and local receiver, excluding the separate PostgreSQL process. Heap samples cannot identify allocation sites. No GC or heap tuning is justified here.

Tomcat permits 16 request threads. LocalEvents uses two virtual-thread workers with up to twelve claims each. The webhook pool defaults to two workers and eight claims per worker. More virtual threads cannot expand the pool or eliminate wallet contention. Each SDK actor reuses an HTTP client. The sender reuses its JDK client with redirects disabled. Profile caching is bounded at 512 entries with 30-second expiry. Profile cache hit rates were not profiled in this payment workload. Financial reads remain authoritative. No cache, collection, pool size, or JVM setting was changed in production.

The only production change is the wallet row lock described in [database findings](DATABASE_OPTIMIZATION.md). The observed deadlock justified it independently of throughput. Retain the transaction boundary, ordered locking, advisory intent lock and separate post-lock spend query.
