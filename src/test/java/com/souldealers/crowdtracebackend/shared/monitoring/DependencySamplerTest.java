package com.souldealers.crowdtracebackend.shared.monitoring;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.registry.HealthContributorRegistry;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DependencySamplerTest {
    private static final Instant NOW = Instant.parse("2026-12-03T10:00:00Z");
    private final HealthContributorRegistry health = mock(HealthContributorRegistry.class);
    private final MeterRegistry meters = new SimpleMeterRegistry();

    private DependencySampler sampler() {
        return new DependencySampler(health, meters, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMillis(300));
    }

    private double up(String dependency) {
        return meters.get(DependencySampler.UP_GAUGE).tag("dependency", dependency).gauge().value();
    }

    @Test
    void reportsEachDependencyAndWhenItSampled() {
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> Health.up().build());
        when(health.getContributor("s3")).thenReturn((HealthIndicator) () -> Health.down().build());
        DependencySampler sampler = sampler();
        assertThat(up("db")).as("unknown until sampled").isNaN();

        sampler.sample();

        assertThat(up("db")).isEqualTo(1);
        assertThat(up("s3")).isEqualTo(0);
        assertThat(meters.get(DependencySampler.SAMPLED_AT_GAUGE).gauge().value()).isEqualTo(NOW.getEpochSecond());
    }

    @Test
    void aHangingCheckCountsAsDownWithinTheTimeout() {
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> {
            try {
                Thread.sleep(10_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Health.up().build();
        });
        DependencySampler sampler = sampler();

        long start = System.nanoTime();
        sampler.sample();

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        assertThat(up("db")).isEqualTo(0);
    }

    @Test
    void aThrowingCheckCountsAsDown() {
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> {
            throw new IllegalStateException("boom");
        });
        DependencySampler sampler = sampler();

        sampler.sample();

        assertThat(up("db")).isEqualTo(0);
    }

    @Test
    void aDependencyWithoutAHealthCheckHasNoSeries() {
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> Health.up().build());

        sampler().sample();

        assertThat(meters.find(DependencySampler.UP_GAUGE).tag("dependency", "s3").gauge()).isNull();
    }

    @Test
    void neverSampledReadsAsEpochZeroSoTheStaleAlertCanFire() {
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> Health.up().build());
        sampler();

        assertThat(meters.get(DependencySampler.SAMPLED_AT_GAUGE).gauge().value()).isZero();
    }

    @Test
    void aCheckStillRunningIsNotStartedAgain() {
        java.util.concurrent.atomic.AtomicInteger started = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        when(health.getContributor("db")).thenReturn((HealthIndicator) () -> {
            started.incrementAndGet();
            while (true) { // ignores interruption, like a blocked socket read
                try {
                    if (release.await(10, java.util.concurrent.TimeUnit.SECONDS)) return Health.up().build();
                } catch (InterruptedException ignored) {
                    // keep blocking
                }
            }
        });
        DependencySampler sampler = sampler();

        sampler.sample();
        sampler.sample();
        sampler.sample();

        assertThat(started).hasValue(1);
        assertThat(up("db")).isZero();
        release.countDown();
        sampler.close();
    }
}
