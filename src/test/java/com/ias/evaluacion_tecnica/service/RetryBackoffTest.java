package com.ias.evaluacion_tecnica.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RetryBackoffTest {

    @Test
    void shouldGrowExponentiallyUpToMaximum() {
        Duration initial = Duration.ofSeconds(5);
        Duration max = Duration.ofMinutes(10);

        assertThat(RetryBackoff.delayFor(1, initial, max)).isEqualTo(Duration.ofSeconds(5));
        assertThat(RetryBackoff.delayFor(2, initial, max)).isEqualTo(Duration.ofSeconds(10));
        assertThat(RetryBackoff.delayFor(3, initial, max)).isEqualTo(Duration.ofSeconds(20));
        assertThat(RetryBackoff.delayFor(10, initial, max)).isEqualTo(max);
        assertThat(RetryBackoff.delayFor(1000, initial, max)).isEqualTo(max);
    }

    @Test
    void shouldMaskAllButLastFourCharacters() {
        assertThat(SensitiveDataMasker.mask("1036654321")).isEqualTo("******4321");
        assertThat(SensitiveDataMasker.mask("123")).isEqualTo("***");
        assertThat(SensitiveDataMasker.mask(null)).isEqualTo("****");
    }

    @Test
    void networkReferenceShouldBeAlphanumericUniqueAndUpToTwentyChars() {
        String first = TransferService.networkReference();
        String second = TransferService.networkReference();

        assertThat(first).matches("[A-Z0-9]{20}");
        assertThat(first).isNotEqualTo(second);
    }
}
