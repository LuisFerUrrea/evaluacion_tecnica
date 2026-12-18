package com.ias.evaluacion_tecnica.config;

import com.ias.evaluacion_tecnica.client.InterbankPaymentStub;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "interbank")
public record InterbankProperties(
        String mode,
        String baseUrl,
        String apiKey,
        String sslBundle,
        Duration connectTimeout,
        Duration readTimeout,
        Dispatcher dispatcher,
        Stub stub
) {
    public record Dispatcher(
            boolean enabled,
            long pollIntervalMs,
            int batchSize,
            int maxAttempts,
            Duration initialBackoff,
            Duration maxBackoff,
            Duration leaseDuration,
            Duration idempotencyWindow
    ) {
    }

    public record Stub(InterbankPaymentStub.Behavior behavior, Duration slowDelay) {
    }

    @Override
    public String toString() {
        return "InterbankProperties[mode=" + mode + ", baseUrl=" + baseUrl + ", apiKey=****]";
    }
}
