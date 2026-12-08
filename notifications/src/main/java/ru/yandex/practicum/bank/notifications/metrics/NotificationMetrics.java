package ru.yandex.practicum.bank.notifications.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class NotificationMetrics {

    public static final String NOTIFICATION_FAILURES = "bank.notifications.failures";

    private final MeterRegistry meterRegistry;

    public NotificationMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordNotificationFailure(String login) {
        Counter.builder(NOTIFICATION_FAILURES)
                .description("Number of notifications that could not be delivered")
                .tag("login", login == null || login.isBlank() ? "unknown" : login)
                .register(meterRegistry)
                .increment();
    }
}
