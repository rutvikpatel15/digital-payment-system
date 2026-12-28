# Capacity estimation

**Hypothetical exercise.** No load was executed at these scales. For actual local observations use [measured batches](BENCHMARK_RESULTS.md). A journey there includes multiple calls, so its throughput is not the TPS in this model.

## Explicit assumptions

Let D be daily active users. Assume 20 API requests and two completed payments per user per day, including status reads within those 20 requests. Spread daily work over 86,400 seconds. Model peak rate as ten times the mean for each stream, not ten times the daily volume.

- API requests/s = 20D / 86,400. Completed payments/s = 2D / 86,400.
- Assume two internal jobs per completed payment, one matching subscription on half the payments, and two matching events for each subscribed payment. Daily internal jobs = 4D. Logical deliveries = 2D. At 1.1 attempts per delivery, outbound attempts = 2.2D.
- Assume 4 decimal kB per API round trip and 2 kB per callback attempt. Combined peak Mbit/s = 10 × (20D × 4,000 + 2.2D × 2,000) × 8 / 86,400 / 1,000,000. Excludes TLS overhead, replication and internal traffic.
- Budget 8 decimal kB per completed payment for retained payment, transfer, ledger, audit and index data. Allow another 2 kB per job and 3 kB per callback attempt for temporary operational data. These are planning inputs, not measured row sizes.

| DAU | API mean / peak RPS | Payments/day | Mean / peak TPS | Jobs/day | Peak jobs/s |
|---:|---:|---:|---:|---:|---:|
| 100,000 | 23.15 / 231.48 | 200000 | 2.31 / 23.15 | 400000 | 46.30 |
| 1,000,000 | 231.48 / 2314.81 | 2000000 | 23.15 / 231.48 | 4000000 | 462.96 |
| 10,000,000 | 2314.81 / 23148.15 | 20000000 | 231.48 / 2314.81 | 40000000 | 4629.63 |

| DAU | Deliveries/day | Attempts/day | Peak attempts/s | Peak Mbit/s | Core GB/day | Total retained GB |
|---:|---:|---:|---:|---:|---:|---:|
| 100000 | 200000 | 220000 | 25.46 | 7.81 | 1.6 | 627.8 |
| 1000000 | 2000000 | 2200000 | 254.63 | 78.15 | 16 | 6278.0 |
| 10000000 | 20000000 | 22000000 | 2546.30 | 781.48 | 160 | 62780.0 |

## Retention and recovery

Assume 365 days of core history and 30 days of operational data. Total decimal GB = D × (16,000 × 365 + 14,600 × 30) / 10⁹. A primary plus one full replica doubles this before backups, WAL, bloat and free space. Only successful internal outbox rows have the documented 30-day pruning rule. The other windows are design inputs. A retention policy must address failed work, replay horizons, privacy and recovery before deletion.

At one million users a ten-minute outage at peak accumulates about 277,778 jobs. To drain in 30 minutes while peak arrivals continue, allow 462.96 + 277,778 / 1,800 ≈ 617.28 jobs/s. Test skewed wallet popularity, additional refunds, callback fan-out and retry storms separately. Estimate worker counts from measured service times and connection waits on the proposed hardware.
