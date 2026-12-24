# Local performance measurements
 
 No timings collected. Run run-performance-tests.bat after setup. The SQL transaction compares scans and an indexed lookup on a temporary 10,000-row table and rolls back. The Java test factory runs 10, 50, 100 and 500 synthetic requests with up to 100 client threads and a four-connection pool. New fixtures accumulate in the test database. Any unexpected failure fails the run.
 
 The printed latency percentiles cover direct Spring controller calls, excluding HTTP and browser time. Payment latency measures acceptance. Queue drain is a separate batch interval. Final balance and reconciliation assertions guard the throughput calculation. Heap is sampled at the end of each workload. No measured CPU, HTTP latency, per-payment completion percentiles or performance improvement is claimed.
 