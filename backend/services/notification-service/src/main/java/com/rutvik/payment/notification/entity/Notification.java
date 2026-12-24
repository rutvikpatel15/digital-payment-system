package com.rutvik.payment.notification.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name="notifications") public class Notification {
  @Id private UUID id;
  @Column(name="event_key",nullable=false,unique=true) private String eventKey;
  @Column(nullable=false) private String topic;
  @Column(nullable=false,columnDefinition="text") private String payload;
  @Column(name="delivered_at",nullable=false) private Instant deliveredAt;
  protected Notification(){}
  public Notification(String eventKey,String topic,String payload){id=UUID.randomUUID();this.eventKey=eventKey;this.topic=topic;this.payload=payload;deliveredAt=Instant.now();}
  public UUID getId(){return id;} public String getEventKey(){return eventKey;} public String getTopic(){return topic;} public String getPayload(){return payload;} public Instant getDeliveredAt(){return deliveredAt;}
}
