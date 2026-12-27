package com.rutvik.payment.local;

import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.beans.factory.annotation.Value;
import java.util.concurrent.*;

@Component @EnableScheduling
public class LocalEvents {
  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(LocalEvents.class);
  public record Delivered(UUID id,String topic,String payload) {}
  private final JdbcTemplate db;
  private final ApplicationEventPublisher publisher;
  private final TransactionTemplate tx;
   private final ExecutorService workers;
   private final int count,batch;
   private final WalletService wallets;
   public LocalEvents(JdbcTemplate db,ApplicationEventPublisher publisher,TransactionTemplate tx,WalletService wallets,
       @Value("${jobs.workers:2}") int count,@Value("${jobs.batch:12}") int size){
     this.db=db; this.publisher=publisher; this.tx=tx; this.wallets=wallets;
     this.count=Math.clamp(count,1,3);
     batch=Math.clamp(size,1,100);
     workers=Executors.newFixedThreadPool(this.count,Thread.ofVirtual().name("delivery-",0).factory());
   }
   @jakarta.annotation.PreDestroy public void close(){workers.close();}
   @Scheduled(initialDelayString="${jobs.initial:1500}",fixedDelayString="${LOCAL_OUTBOX_POLL_MS:1500}")
   public void deliver(){
     var tasks=new ArrayList<CompletableFuture<Void>>();
     for(int n=0;n<count;n++) tasks.add(CompletableFuture.runAsync(this::drain,workers));
     CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
   }
   private void drain(){
     for(int n=0;n<batch;n++){
       UUID token=UUID.randomUUID();
       var rows=db.queryForList("""
           UPDATE transaction_schema.outbox_events SET status='PROCESSING',claim_token=?,
           processing_started_at=now(),lease_expires_at=now()+interval '45 seconds'
           WHERE id=(SELECT id FROM transaction_schema.outbox_events WHERE
             (status IN ('PENDING','RETRY') AND available_at<=now()) OR
             (status='PROCESSING' AND lease_expires_at<now())
             ORDER BY available_at,id LIMIT 1 FOR UPDATE SKIP LOCKED)
           RETURNING id,topic,event_key,payload::text AS body,payload->>'ownerId' AS recipient,retry_count
           """,token);
       if(rows.isEmpty())return;
       var job=rows.getFirst();
       UUID id=(UUID)job.get("id");
       try {
         tx.executeWithoutResult(t->{
           if(db.queryForList("SELECT id FROM transaction_schema.outbox_events WHERE id=? AND claim_token=? AND status='PROCESSING' AND lease_expires_at>clock_timestamp() FOR UPDATE",id,token).isEmpty())return;
           String topic=(String)job.get("topic");
           if(topic.equals("payment.request"))topic=wallets.settle(UUID.fromString((String)job.get("event_key")));
           db.update("INSERT INTO notification_schema.notifications(id,owner_id,event_key,topic,payload) VALUES(?,?,?,?,?) ON CONFLICT(event_key) DO NOTHING",
             UUID.randomUUID(),UUID.fromString((String)job.get("recipient")),job.get("event_key"),topic,job.get("body"));
           db.update("UPDATE transaction_schema.outbox_events SET status='SUCCESS',published_at=now(),error_message=null WHERE id=?",id);
           publisher.publishEvent(new Delivered(id,topic,(String)job.get("body")));
         });
       } catch(RuntimeException failure){
         int attempt=(Integer)job.get("retry_count")+1;
         log.atWarn().addKeyValue("jobId",id).addKeyValue("attempt",attempt)
             .addKeyValue("exception",failure.getClass().getSimpleName()).log("Internal delivery failed");
         int delay=(1<<Math.min(attempt,9))+ThreadLocalRandom.current().nextInt(4);
         tx.executeWithoutResult(t->{
           int changed=db.update("UPDATE transaction_schema.outbox_events SET status=?,retry_count=?,error_message=?,available_at=now()+? * interval '1 second' WHERE id=? AND claim_token=? AND status='PROCESSING' AND lease_expires_at>clock_timestamp()",
             attempt>=6?"DEAD_LETTER":"RETRY",attempt,failure.getClass().getSimpleName(),delay,id,token);
           if(changed==1 && attempt>=6 && "payment.request".equals(job.get("topic")))db.update("UPDATE payment_schema.payments SET status='FAILED' WHERE id=? AND status='PENDING'",UUID.fromString((String)job.get("event_key")));
         });
       }
     }
   }
   @Scheduled(fixedDelay=3600000)
   public void prune(){db.update("DELETE FROM transaction_schema.outbox_events WHERE status='SUCCESS' AND published_at<now()-interval '30 days'");}
 }
