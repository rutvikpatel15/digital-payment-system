package com.rutvik.payment.notification.consumer;

import com.rutvik.payment.notification.entity.Notification;
import com.rutvik.payment.notification.repository.NotificationRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component public class WalletEventConsumer {
  private final NotificationRepository notifications;
  public WalletEventConsumer(NotificationRepository notifications){this.notifications=notifications;}
  @KafkaListener(topics={"wallet.transfer.completed","wallet.deposit.completed"},groupId="payment-notifications")
  @Transactional public void receive(ConsumerRecord<String,String> record){
    if(record.key()==null||record.key().isBlank())throw new IllegalArgumentException("Event key required");
    if(!notifications.existsByEventKey(record.key()))notifications.saveAndFlush(new Notification(record.key(),record.topic(),record.value()));
  }
}
