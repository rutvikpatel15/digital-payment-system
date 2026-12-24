package com.rutvik.payment.local;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

import com.rutvik.payment.local.OperationsController.*;
import org.springframework.stereotype.Service;

@Service
public class OperationsService {
   private final JdbcTemplate db;
   public OperationsService(JdbcTemplate db){this.db=db;}

  public List<Map<String,Object>> accounts() {
     return db.queryForList("SELECT id,email,role,created_at FROM auth_schema.accounts ORDER BY created_at DESC LIMIT 100");
   }

  public List<Map<String,Object>> analytics(String period) {
     if(!Set.of("day","month").contains(period))throw new IllegalArgumentException("Choose day or month");
     return db.queryForList("SELECT date_trunc(?,created_at)::date AS day,sum(amount) AS volume,count(*) AS operations FROM payment_schema.payments WHERE status IN ('CONFIRMED','PROCESSING','SHIPPED','DELIVERED','COMPLETED') GROUP BY 1 ORDER BY 1 DESC LIMIT 31",period);
   }

  public List<Map<String,Object>> refunds() {
     return db.queryForList("SELECT * FROM payment_schema.refunds ORDER BY created_at DESC LIMIT 100");
   }

  public Map<String,Object> reconciliation() {
     return db.queryForMap("SELECT count(*) AS wallets,count(*) FILTER(WHERE balance<>net) AS mismatches FROM (SELECT w.id,w.balance,coalesce(sum(l.amount),0) net FROM wallet_schema.wallets w LEFT JOIN transaction_schema.ledger_entries l ON l.account_id=w.id::text GROUP BY w.id) q");
   }
 }
