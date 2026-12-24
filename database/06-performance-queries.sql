BEGIN;
 CREATE TEMP TABLE sample_workload AS SELECT n AS id, n%1000 AS owner_id,n::numeric/100 AS amount FROM generate_series(1,10000) n;
 ANALYZE sample_workload;
 EXPLAIN (ANALYZE, BUFFERS) SELECT sum(amount) FROM sample_workload WHERE owner_id=42;
 CREATE INDEX ON sample_workload(owner_id);
 ANALYZE sample_workload;
 EXPLAIN (ANALYZE, BUFFERS) SELECT sum(amount) FROM sample_workload WHERE owner_id=42;
 ROLLBACK;
 