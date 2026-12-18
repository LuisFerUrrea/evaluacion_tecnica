package com.ias.evaluacion_tecnica.service;

import com.ias.evaluacion_tecnica.exception.QueryCapacityExceededException;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueryConcurrencyLimiterTest {

    @Test
    void shouldRejectWhenAllPermitsAreBusyAndReleaseAfterwards() throws Exception {
        QueryConcurrencyLimiter limiter = new QueryConcurrencyLimiter(1, 50);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            executor.submit(() -> limiter.execute(() -> {
                started.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return null;
            }));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            assertThatThrownBy(() -> limiter.execute(() -> "x")).isInstanceOf(QueryCapacityExceededException.class);

            release.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
            assertThat(limiter.execute(() -> "ok")).isEqualTo("ok");
            assertThat(limiter.availablePermits()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldReleasePermitWhenQueryFails() {
        QueryConcurrencyLimiter limiter = new QueryConcurrencyLimiter(1, 50);

        assertThatThrownBy(() -> limiter.execute(() -> {
            throw new IllegalStateException("db");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(limiter.availablePermits()).isEqualTo(1);
    }
}

