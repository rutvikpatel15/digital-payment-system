package com.rutvik.payment.notification.repository;

import com.rutvik.payment.notification.entity.Notification;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface NotificationRepository extends JpaRepository<Notification,UUID>{
  boolean existsByEventKey(String eventKey);
  Page<Notification> findByTopic(String topic,Pageable pageable);
}
