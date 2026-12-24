package com.rutvik.payment.wallet.entity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
@Entity @Table(name="outbox_events")
public class OutboxEvent {
  @Id private UUID id;
  @Column(nullable=false) private String topic;
  @Column(nullable=false) private String eventKey;
  @Column(nullable=false,columnDefinition="text") private String payload;
  private Instant publishedAt;
  protected OutboxEvent(){}
  public OutboxEvent(String topic,String eventKey,String payload){this.id=UUID.randomUUID();this.topic=topic;this.eventKey=eventKey;this.payload=payload;}
  public UUID getId(){return id;} public String getTopic(){return topic;} public String getEventKey(){return eventKey;} public String getPayload(){return payload;}
  public void markPublished(){publishedAt=Instant.now();}
}
