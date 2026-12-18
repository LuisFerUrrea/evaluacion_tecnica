package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.exception.QueryCapacityExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Bulkhead para consultas pesadas: limita cuantas pueden ocupar conexiones del pool al mismo tiempo,
 * reservando capacidad para las transferencias. Si no hay cupo, falla rapido en lugar de encolar.
 */
@Component
public class QueryConcurrencyLimiter {

    private final Semaphore permits;
    private final long acquireTimeoutMs;

    public QueryConcurrencyLimiter(@Value("${movements.query.max-concurrent:8}") int maxConcurrent,
                                   @Value("${movements.query.acquire-timeout-ms:500}") long acquireTimeoutMs) {
        this.permits = new Semaphore(maxConcurrent, true);
        this.acquireTimeoutMs = acquireTimeoutMs;
    }

    public <T> T execute(Supplier<T> query) {
        acquire();
        try {
            return query.get();
        } finally {
            permits.release();
        }
    }

    public int availablePermits() {
        return permits.availablePermits();
    }

    private void acquire() {
        try {
            if (!permits.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS)) {
                throw new QueryCapacityExceededException();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new QueryCapacityExceededException();
        }
    }
}

