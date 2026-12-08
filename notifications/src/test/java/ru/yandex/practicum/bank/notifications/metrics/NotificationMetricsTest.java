package ru.yandex.practicum.bank.notifications.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final NotificationMetrics metrics = new NotificationMetrics(registry);

    @Test
    void shouldCountNotificationFailuresByLogin() {
        metrics.recordNotificationFailure("ivanov");

        assertThat(registry.get(NotificationMetrics.NOTIFICATION_FAILURES)
                .tag("login", "ivanov")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void shouldUseUnknownTagForMissingLogin() {
        metrics.recordNotificationFailure(null);

        assertThat(registry.get(NotificationMetrics.NOTIFICATION_FAILURES)
                .tag("login", "unknown")
                .counter()
                .count()).isEqualTo(1.0);
    }
}
