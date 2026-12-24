package com.rutvik.payment.wallet.repository;
import com.rutvik.payment.wallet.entity.OutboxEvent;
import org.springframework.data.jpa.repository.*;
import java.util.*;
public interface OutboxRepository extends JpaRepository<OutboxEvent,UUID>{
  @Query(value="select * from outbox_events where published_at is null order by id limit 100 for update skip locked",nativeQuery=true) List<OutboxEvent> unpublished();
}
