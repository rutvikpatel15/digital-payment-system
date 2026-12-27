package com.rutvik.payment.wallet;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import static org.mockito.Mockito.*;
import com.rutvik.payment.wallet.entity.OutboxEvent;
import com.rutvik.payment.wallet.event.OutboxPublisher;
import com.rutvik.payment.wallet.repository.OutboxRepository;
import org.springframework.kafka.core.KafkaTemplate;
import java.util.concurrent.*;

class OutboxRecoveryTest {
    @Test void interruptedPublishPreservesSignalAndCanRetry() throws Exception {
        var repo = mock(OutboxRepository.class);
        KafkaTemplate<String,String> broker = mock(KafkaTemplate.class);
        var event = spy(new OutboxEvent("wallet.transfer.completed", "tx", "{}"));
        when(repo.unpublished()).thenReturn(List.of(event));
        CompletableFuture<org.springframework.kafka.support.SendResult<String,String>> pending = mock(CompletableFuture.class);
        when(pending.get(5, TimeUnit.SECONDS)).thenThrow(new InterruptedException());
        when(broker.send(event.getTopic(), "tx", "{}")).thenReturn(pending, CompletableFuture.completedFuture(null));
        var publisher = new OutboxPublisher(repo, broker);
        try {
            var failure = assertThrows(IllegalStateException.class, publisher::publish);
            assertInstanceOf(InterruptedException.class, failure.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        verify(event, never()).markPublished();
        publisher.publish();
        verify(event).markPublished();
    }
}
