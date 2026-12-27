package com.rutvik.payment.wallet.event;

import com.rutvik.payment.wallet.repository.OutboxRepository;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.TimeUnit;

@Component public class OutboxPublisher {
  private final OutboxRepository events;private final KafkaTemplate<String,String> kafka;
  public OutboxPublisher(OutboxRepository events,KafkaTemplate<String,String> kafka){this.events=events;this.kafka=kafka;}
  @Scheduled(fixedDelayString="${outbox.poll-delay-ms:1000}")
  @Transactional public void publish(){
    for(var event:events.unpublished()){
      try {kafka.send(event.getTopic(),event.getEventKey(),event.getPayload()).get(5,TimeUnit.SECONDS);event.markPublished();}
      catch(Exception failure){
        if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
        throw new IllegalStateException("Could not publish outbox event "+event.getId(),failure);}
    }
  }
}
