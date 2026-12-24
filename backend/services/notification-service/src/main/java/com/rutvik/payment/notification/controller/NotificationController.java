package com.rutvik.payment.notification.controller;

import com.rutvik.payment.notification.entity.Notification;
import com.rutvik.payment.notification.repository.NotificationRepository;
import org.springframework.data.domain.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/notifications") public class NotificationController {
  private final NotificationRepository notifications;
  public NotificationController(NotificationRepository notifications){this.notifications=notifications;}
  @GetMapping("/{id}") public Notification get(@PathVariable UUID id){return notifications.findById(id).orElseThrow();}
  @GetMapping public Page<Notification> byTopic(@RequestParam String topic,@RequestParam(defaultValue="0") int page){return notifications.findByTopic(topic,PageRequest.of(page,20,Sort.by("deliveredAt").descending()));}
}
