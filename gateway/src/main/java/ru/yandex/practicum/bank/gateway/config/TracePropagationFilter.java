package ru.yandex.practicum.bank.gateway.config;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Propagates the current tracing context to downstream services.
 *
 * <p>Spring Cloud Gateway routes requests through Reactor Netty rather than an
 * auto-instrumented {@code RestClient}, so B3 headers are added explicitly.
 */
@Component
public class TracePropagationFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(TracePropagationFilter.class);

    private final Tracer tracer;

    public TracePropagationFilter(Tracer tracer) {
        this.tracer = tracer;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var method = exchange.getRequest().getMethod();
        var path = exchange.getRequest().getPath().value();
        log.info("Gateway request {} {}", method, path);

        Mono<Void> result;
        Span span = tracer.currentSpan();
        if (span == null) {
            log.debug("No active span for {} {}", method, path);
            result = chain.filter(exchange);
        } else {
            var context = span.context();
            ServerHttpRequest request = exchange.getRequest().mutate()
                    .headers(headers -> {
                        headers.set("X-B3-TraceId", context.traceId());
                        headers.set("X-B3-SpanId", context.spanId());
                        if (context.parentId() != null) {
                            headers.set("X-B3-ParentSpanId", context.parentId());
                        }
                        headers.set("X-B3-Sampled",
                                Boolean.TRUE.equals(context.sampled()) ? "1" : "0");
                    })
                    .build();

            log.debug("Propagating trace {} span {} for {} {}", context.traceId(),
                    context.spanId(), request.getMethod(), request.getPath());

            result = chain.filter(exchange.mutate().request(request).build());
        }

        return result.doOnError(exception ->
                log.error("Gateway request failed: {} {}", method, path, exception));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }
}
