# Phase 7 local measurements

Windows 11, Intel Core i5-1135G7 at 2.40 GHz, 8 logical processors, 31.65 GiB installed memory, Java 21.0.11, Spring Boot 3.5.16, Maven 3.9.16, PostgreSQL 18.4. Measured on one host with a fresh cluster and embedded loopback application per configuration. The SDK, receiver and application share a Maven test JVM. No external traffic or production accounts.

An initial pilot failed at five clients with a wallet foreign-key deadlock. See [lock diagnosis](DATABASE_OPTIMIZATION.md). Both completed comparisons use the corrected lock. There is no valid full throughput estimate for the prior lock implementation.

Each comparison seeded 1,000 historical payments on two wallets, warmed balance reads for two seconds, then ran two rounds of ten journeys at each level. Duration cap 60 seconds, timeout 30 seconds, no ramp, alternating directions, no injected failures. The only tuning change was the internal worker poll delay. Webhook polling remained at one second. The default application configuration remains unchanged.

## Measured batches

All latencies below are in milliseconds. P95 and P99 coincide for ten observations under nearest rank. The sample size cannot support strong tail estimates.

| Poll | Clients | Round | SDK calls | RPS | TPS | Accept p50 | Accept p95/p99 | Complete p50 | Complete p95/p99 | Webhook p95 | Jobs/s |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
|1500|1|1|221|13.62|0.62|8.52|23.81|1318.00|1446.45|617.86|3.08|
|1500|1|2|231|13.77|0.60|5.80|7.48|1339.02|1442.14|946.86|2.98|
|1500|5|1|229|50.75|2.22|8.31|43.74|1306.19|1460.17|968.69|11.08|
|1500|5|2|234|50.60|2.16|6.20|7.96|1331.86|1447.86|1279.99|10.81|
|1500|10|1|211|46.42|2.20|15.23|22.02|1137.12|1231.45|1793.45|11.00|
|1500|10|2|220|49.14|2.23|7.60|18.77|1222.54|1251.58|1146.93|11.17|
|200|1|1|124|28.15|2.27|9.50|46.95|156.00|264.04|973.28|11.35|
|200|1|2|127|32.44|2.55|6.36|10.04|234.40|260.07|934.45|12.77|
|200|5|1|126|42.68|3.39|7.61|10.62|231.22|240.04|2201.00|16.94|
|200|5|2|127|44.70|3.52|6.83|7.87|226.84|236.37|1987.90|17.60|
|200|10|1|133|45.12|3.39|30.95|42.04|314.90|439.21|1722.55|16.96|
|200|10|2|131|43.98|3.36|35.48|39.46|298.89|436.47|1751.40|16.79|

The 1,500 ms comparison completed 1,346 successful SDK calls in 51.155 seconds. The 200 ms comparison completed 768 in 20.040 seconds. Each completed 60 journeys, 300 internal jobs and 210 signed webhook deliveries. Both reported zero SDK failures, zero timeouts and 0% errors. Faster completion required fewer status calls. The same request count per journey is not guaranteed.

The separate five-client shared-wallet recovery smoke used a 20 ms receiver delay, one initial HTTP 503, five journeys and 62 successful SDK calls. It reached 25.07 RPS and 2.02 TPS. The post-batch duplicate submission, duplicate refund and five expired claims completed in 2,221.90 ms. All financial assertions passed. Receiver failures are separate from SDK errors.

## Local evidence

| Experiment | Directory under target |
|---|---|
| Default poll | performance-fe59c9362869458188eda9280a46d0bf |
| Faster poll | performance-d0c236aad975402491420ab3c2847a35 |
| Recovery | performance-077b6ce2b62e4019bff2246d176ce77d |

Use [the runner guide](PERFORMANCE.md) for metric definitions and commands. Report directories are machine-local generated output.
