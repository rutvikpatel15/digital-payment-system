package com.rutvik.payment.local.webhook;

import com.rutvik.payment.local.webhook.WebhookController.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Owner-scoped subscription commands and history projections, separate from delivery claims. */
@Service
final class WebhookSubscriptions {
    private final JdbcTemplate db;
    private final WebhookSecurity security;

    WebhookSubscriptions(JdbcTemplate db, WebhookSecurity security) {
        this.db=db;
        this.security=security;
    }

    private static long offset(int page, int size) {
        if (page<0 || size<1 || size>100) throw new IllegalArgumentException("Invalid pagination");
        return (long)page*size;
    }

    private Subscription subscription(ResultSet row, int index) throws SQLException {
        return new Subscription(row.getObject("id", UUID.class),row.getString("destination"),
                row.getBoolean("enabled"),row.getTimestamp("created_at").toInstant());
    }

    private Issued issued(ResultSet row, int index) throws SQLException {
        var sub = subscription(row,index);
        return new Issued(sub, security.secret(sub.id(),row.getObject("key_version", UUID.class)));
    }

    Issued register(UUID owner, Endpoint input) {
        security.destination(input.destination());
        return db.queryForObject("""
            INSERT INTO transaction_schema.webhook_subscriptions(id,owner_id,destination)
            VALUES(?,?,?) RETURNING *
            """,this::issued,UUID.randomUUID(),owner,input.destination());
    }

    List<Subscription> list(UUID owner, int page, int size) {
        return db.query("""
            SELECT * FROM transaction_schema.webhook_subscriptions WHERE owner_id=?
            ORDER BY created_at DESC,id LIMIT ? OFFSET ?
            """,this::subscription,owner,size,offset(page,size));
    }

    Issued replace(UUID owner, UUID id, Endpoint input) {
        security.destination(input.destination());
        return db.queryForObject("""
            UPDATE transaction_schema.webhook_subscriptions SET destination=?,key_version=gen_random_uuid()
            WHERE id=? AND owner_id=? RETURNING *
            """,this::issued,input.destination(),id,owner);
    }

    Issued rotate(UUID owner, UUID id) {
        if (!security.configured()) throw new IllegalStateException("Webhook signing is not configured");
        return db.queryForObject("""
            UPDATE transaction_schema.webhook_subscriptions SET key_version=gen_random_uuid()
            WHERE id=? AND owner_id=? RETURNING *
            """,this::issued,id,owner);
    }

    Subscription state(UUID owner, UUID id, State input) {
        return db.queryForObject("""
            UPDATE transaction_schema.webhook_subscriptions SET enabled=?
            WHERE id=? AND owner_id=? RETURNING *
            """,this::subscription,input.enabled(),id,owner);
    }

    void delete(UUID owner, UUID id) {
        db.queryForObject("DELETE FROM transaction_schema.webhook_subscriptions WHERE id=? AND owner_id=? RETURNING id",
                UUID.class,id,owner);
    }

    private void requireOwner(UUID owner, UUID id) {
        db.queryForObject("SELECT id FROM transaction_schema.webhook_subscriptions WHERE id=? AND owner_id=?",
                UUID.class,id,owner);
    }

    List<Delivery> deliveries(UUID owner, UUID id, boolean failed, int page, int size) {
        requireOwner(owner,id);
        return db.query("""
            SELECT d.*,e.event_type FROM transaction_schema.webhook_deliveries d
            JOIN transaction_schema.webhook_events e ON e.id=d.event_id
            WHERE d.subscription_id=? AND (NOT ? OR d.status='DEAD_LETTER')
            ORDER BY d.created_at DESC,d.id LIMIT ? OFFSET ?
            """,(r,n) -> new Delivery(r.getObject("id",UUID.class),r.getObject("event_id",UUID.class),
                r.getString("event_type"),r.getString("status"),r.getInt("attempts"),
                r.getTimestamp("created_at").toInstant(),r.getTimestamp("due_at").toInstant()),
                id,failed,size,offset(page,size));
    }

    List<Attempt> attempts(UUID owner, UUID id, UUID delivery, int page, int size) {
        requireOwner(owner,id);
        return db.query("""
            SELECT a.* FROM transaction_schema.webhook_attempts a
            JOIN transaction_schema.webhook_deliveries d ON d.id=a.delivery_id
            WHERE d.subscription_id=? AND d.id=? ORDER BY a.attempt DESC LIMIT ? OFFSET ?
            """,(r,n) -> new Attempt(r.getInt("attempt"),r.getString("outcome"),
                r.getObject("http_status",Integer.class),r.getTimestamp("started_at").toInstant(),
                r.getTimestamp("finished_at")==null ? null : r.getTimestamp("finished_at").toInstant()),
                id,delivery,size,offset(page,size));
    }

    void retry(UUID owner, UUID id, UUID delivery) {
        requireOwner(owner,id);
        if (db.update("""
            UPDATE transaction_schema.webhook_deliveries d
            SET status='RETRY',cycle_attempts=0,due_at=clock_timestamp()
            FROM transaction_schema.webhook_subscriptions s
            WHERE d.id=? AND d.subscription_id=s.id AND s.id=? AND s.owner_id=? AND s.enabled
              AND d.status='DEAD_LETTER'
            """,delivery,id,owner)!=1) throw new IllegalStateException("Delivery not eligible for retry");
    }
}
