package ru.yandex.practicum.bank.transfer.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TransferMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final TransferMetrics metrics = new TransferMetrics(registry);

    @Test
    void shouldCountTransferFailuresBySenderAndRecipient() {
        metrics.recordTransferFailure("ivanov", "petrov");
        metrics.recordTransferFailure("ivanov", "petrov");

        assertThat(registry.get(TransferMetrics.TRANSFER_FAILURES)
                .tag("sender", "ivanov")
                .tag("recipient", "petrov")
                .counter()
                .count()).isEqualTo(2.0);
    }

    @Test
    void shouldUseUnknownTagForMissingLogins() {
        metrics.recordTransferFailure(null, " ");

        assertThat(registry.get(TransferMetrics.TRANSFER_FAILURES)
                .tag("sender", "unknown")
                .tag("recipient", "unknown")
                .counter()
                .count()).isEqualTo(1.0);
    }
}
