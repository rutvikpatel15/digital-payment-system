package com.rutvik.payment.notification;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.rutvik.payment.notification.consumer.WalletEventConsumer;
import com.rutvik.payment.notification.controller.NotificationController;
import com.rutvik.payment.notification.entity.Notification;
import com.rutvik.payment.notification.repository.NotificationRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.data.domain.*;

class NotificationDeliveryTest {
    final NotificationRepository repo = mock(NotificationRepository.class);
    final WalletEventConsumer consumer = new WalletEventConsumer(repo);
    final String topic = "wallet.deposit.completed";

    @Test void replayReturnsOneStoredDelivery() {
        var record = new ConsumerRecord<>(topic, 0, 1L, "deposit-1", "payload");
        when(repo.existsByEventKey(record.key())).thenReturn(false, true);
        consumer.receive(record);
        consumer.receive(record);
        var capture = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(repo).saveAndFlush(capture.capture());
        var saved = capture.getValue();
        when(repo.findById(saved.getId())).thenReturn(Optional.of(saved));
        var api = new NotificationController(repo);
        var result = api.get(saved.getId());
        assertEquals(record.key(), result.getEventKey());
        assertEquals(topic, result.getTopic());
        assertEquals(record.value(), result.getPayload());
        assertNotNull(result.getDeliveredAt());
        api.byTopic(topic, 2);
        verify(repo).findByTopic(topic, PageRequest.of(2, 20, Sort.by("deliveredAt").descending()));
    }

    @Test void missingKeysCannotEnterStorage() {
        for (String key : Arrays.asList(null, " ")) {
            assertThrows(IllegalArgumentException.class, () ->
                    consumer.receive(new ConsumerRecord<>(topic, 0, 1L, key, "{}")));
        }
        verifyNoInteractions(repo);
    }
}
