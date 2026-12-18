package com.ias.evaluacion_tecnica.service;

import java.time.Duration;

public final class RetryBackoff {

    private static final int MAX_SHIFT = 20;

    private RetryBackoff() {
    }

    public static Duration delayFor(int attempt, Duration initial, Duration max) {
        int exponent = Math.min(Math.max(attempt, 1) - 1, MAX_SHIFT);
        Duration delay = initial.multipliedBy(1L << exponent);
        return delay.compareTo(max) > 0 ? max : delay;
    }
}
