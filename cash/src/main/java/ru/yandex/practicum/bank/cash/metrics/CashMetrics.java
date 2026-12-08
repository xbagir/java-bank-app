package ru.yandex.practicum.bank.cash.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class CashMetrics {

    public static final String WITHDRAW_FAILURES = "bank.cash.withdraw.failures";

    private final MeterRegistry meterRegistry;

    public CashMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordWithdrawFailure(String login) {
        Counter.builder(WITHDRAW_FAILURES)
                .description("Number of unsuccessful cash withdrawal attempts")
                .tag("login", login == null || login.isBlank() ? "unknown" : login)
                .register(meterRegistry)
                .increment();
    }
}
