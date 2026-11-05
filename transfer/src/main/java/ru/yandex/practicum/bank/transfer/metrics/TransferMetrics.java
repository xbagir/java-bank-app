package ru.yandex.practicum.bank.transfer.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class TransferMetrics {

    public static final String TRANSFER_FAILURES = "bank.transfer.failures";

    private final MeterRegistry meterRegistry;

    public TransferMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordTransferFailure(String sender, String recipient) {
        Counter.builder(TRANSFER_FAILURES)
                .description("Number of unsuccessful money transfer attempts")
                .tag("sender", tagValue(sender))
                .tag("recipient", tagValue(recipient))
                .register(meterRegistry)
                .increment();
    }

    private String tagValue(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
