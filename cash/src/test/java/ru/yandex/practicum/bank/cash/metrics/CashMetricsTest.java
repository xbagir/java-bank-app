package ru.yandex.practicum.bank.cash.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CashMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final CashMetrics metrics = new CashMetrics(registry);

    @Test
    void shouldCountWithdrawFailuresByLogin() {
        metrics.recordWithdrawFailure("ivanov");
        metrics.recordWithdrawFailure("ivanov");
        metrics.recordWithdrawFailure("petrov");

        assertThat(registry.get(CashMetrics.WITHDRAW_FAILURES)
                .tag("login", "ivanov")
                .counter()
                .count()).isEqualTo(2.0);
        assertThat(registry.get(CashMetrics.WITHDRAW_FAILURES)
                .tag("login", "petrov")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void shouldUseUnknownTagForMissingLogin() {
        metrics.recordWithdrawFailure(null);

        assertThat(registry.get(CashMetrics.WITHDRAW_FAILURES)
                .tag("login", "unknown")
                .counter()
                .count()).isEqualTo(1.0);
    }
}
