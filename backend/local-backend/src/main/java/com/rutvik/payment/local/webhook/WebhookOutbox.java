package com.rutvik.payment.local.webhook;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WebhookOutbox {
    record Job(UUID id, UUID claim, UUID subscription, UUID version, String destination,
               String body, int attempt, int cycle, UUID eventId, UUID correlationId) {
        @Override public String toString() { return "Job[" + id + "]"; }
    }

    private final JdbcTemplate db;
    WebhookOutbox(JdbcTemplate db) { this.db=db; }

    // Claim and journal the start together. HTTP runs only after this method commits.
    @Transactional
    public Job claim(int maxAttempts, int leaseSeconds) {
        var candidates = db.queryForList("""
            SELECT d.id,d.status,d.attempts,d.cycle_attempts,d.subscription_id,s.key_version,d.event_id,
                   (e.body->>'correlationId')::uuid AS correlation_id,
                   s.destination,e.body::text AS body
            FROM transaction_schema.webhook_deliveries d
            JOIN transaction_schema.webhook_subscriptions s ON s.id=d.subscription_id
            JOIN transaction_schema.webhook_events e ON e.id=d.event_id
            WHERE s.enabled AND ((d.status IN ('PENDING','RETRY') AND d.due_at<=now())
              OR (d.status='PROCESSING' AND d.lease_until<=now()))
            ORDER BY d.due_at,d.id LIMIT 1 FOR UPDATE OF d SKIP LOCKED
            """);
        if (candidates.isEmpty()) return null;
        var row=candidates.getFirst();
        UUID id=(UUID)row.get("id");
        int previous=(int)row.get("attempts");
        int cycle=(int)row.get("cycle_attempts");
        if ("PROCESSING".equals(row.get("status"))) {
            endAttempt(id,previous,"LEASE_EXPIRED",null);
        }
        if (cycle>=maxAttempts) {
            db.update("""
                UPDATE transaction_schema.webhook_deliveries
                SET status='DEAD_LETTER',claim=NULL,lease_until=NULL WHERE id=?
                """,id);
            return null;
        }
        UUID claim=UUID.randomUUID();
        db.update("""
            UPDATE transaction_schema.webhook_deliveries SET status='PROCESSING',claim=?,
              lease_until=clock_timestamp()+? * interval '1 second',
              attempts=attempts+1,cycle_attempts=cycle_attempts+1 WHERE id=?
            """,claim,leaseSeconds,id);
        db.update("INSERT INTO transaction_schema.webhook_attempts(delivery_id,attempt) VALUES(?,?)",id,previous+1);
        return new Job(id,claim,(UUID)row.get("subscription_id"),(UUID)row.get("key_version"),
                (String)row.get("destination"),(String)row.get("body"),previous+1,cycle+1,
                (UUID)row.get("event_id"),(UUID)row.get("correlation_id"));
    }

    @Transactional
    public boolean finish(Job job, String status, String outcome, Integer code, long delayMs) {
        int changed=db.update("""
            UPDATE transaction_schema.webhook_deliveries SET status=?,claim=NULL,lease_until=NULL,
              due_at=clock_timestamp()+? * interval '1 millisecond'
            WHERE id=? AND status='PROCESSING' AND claim=? AND lease_until>clock_timestamp()
            """,status,delayMs,job.id(),job.claim());
        if (changed==0) return false;
        endAttempt(job.id(),job.attempt(),outcome,code);
        return true;
    }

    private void endAttempt(UUID id, int attempt, String outcome, Integer code) {
        db.update("""
            UPDATE transaction_schema.webhook_attempts SET outcome=?,http_status=?,finished_at=clock_timestamp()
            WHERE delivery_id=? AND attempt=?
            """,outcome,code,id,attempt);
    }

    long events() {
        return db.queryForObject("SELECT count(*) FROM transaction_schema.webhook_events",Long.class);
    }

    long count(String status) {
        return db.queryForObject("SELECT count(*) FROM transaction_schema.webhook_deliveries WHERE status=?",
                Long.class,status);
    }
}
