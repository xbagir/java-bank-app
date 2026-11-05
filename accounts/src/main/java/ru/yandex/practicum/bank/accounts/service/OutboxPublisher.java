package ru.yandex.practicum.bank.accounts.service;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.yandex.practicum.bank.accounts.client.KafkaNotificationPublisher;
import ru.yandex.practicum.bank.accounts.client.NotificationRequest;
import ru.yandex.practicum.bank.accounts.model.OutboxEvent;
import ru.yandex.practicum.bank.accounts.repository.OutboxEventRepository;

import java.time.Instant;
import java.util.List;

@Service
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaNotificationPublisher notificationPublisher;
    private final int maxAttempts;
    private final TransactionTemplate transactionTemplate;
    private final Tracer tracer;

    public OutboxPublisher(OutboxEventRepository outboxEventRepository,
                           KafkaNotificationPublisher notificationPublisher,
                           @Value("${outbox.max-attempts:5}") int maxAttempts,
                           PlatformTransactionManager transactionManager,
                           Tracer tracer) {
        this.outboxEventRepository = outboxEventRepository;
        this.notificationPublisher = notificationPublisher;
        this.maxAttempts = maxAttempts;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.tracer = tracer;
    }

    @Scheduled(fixedDelayString = "${outbox.publish-delay:5000}")
    public void publishPendingEvents() {
        List<OutboxEvent> batch = transactionTemplate.execute(status -> {
            List<OutboxEvent> events = outboxEventRepository.claimBatch(20);
            events.forEach(OutboxEvent::markProcessing);
            outboxEventRepository.saveAll(events);
            return events;
        });
        if (batch == null || batch.isEmpty()) {
            return;
        }
        for (OutboxEvent event : batch) {
            boolean delivered = publish(event);
            transactionTemplate.executeWithoutResult(status -> {
                OutboxEvent current = outboxEventRepository.findById(event.getId()).orElse(null);
                if (current == null) {
                    return;
                }
                if (delivered) {
                    current.markSent();
                    log.debug("Notification event {} delivered", current.getId());
                } else {
                    current.recordFailure(maxAttempts, "Notification delivery failed");
                    if (current.getRetryCount() >= maxAttempts) {
                        log.error("Notification event {} still undelivered after {} attempts",
                                current.getId(), current.getRetryCount());
                    } else {
                        log.warn("Notification event {} was not delivered, attempt {}/{}",
                                current.getId(), current.getRetryCount(), maxAttempts);
                    }
                }
                outboxEventRepository.save(current);
            });
        }
    }

    @Scheduled(fixedDelayString = "${outbox.recovery-delay:60000}")
    public void recoverStuckEvents() {
        transactionTemplate.executeWithoutResult(status ->
                outboxEventRepository.resetStuck(Instant.now().minusSeconds(300)));
    }

    private boolean publish(OutboxEvent event) {
        NotificationRequest request = new NotificationRequest(
                event.getEventId(), event.getRecipient(), event.getType(), event.getMessage());
        TraceContext parent = parentContext(event);
        if (parent == null) {
            return notificationPublisher.send(request);
        }
        Span span = tracer.spanBuilder().setParent(parent).name("outbox.publish").start();
        try (Tracer.SpanInScope scope = tracer.withSpan(span)) {
            return notificationPublisher.send(request);
        } catch (RuntimeException exception) {
            span.error(exception);
            throw exception;
        } finally {
            span.end();
        }
    }

    private TraceContext parentContext(OutboxEvent event) {
        if (event.getTraceId() == null || event.getSpanId() == null) {
            return null;
        }
        return tracer.traceContextBuilder()
                .traceId(event.getTraceId())
                .spanId(event.getSpanId())
                .sampled(event.getTraceSampled())
                .build();
    }
}
