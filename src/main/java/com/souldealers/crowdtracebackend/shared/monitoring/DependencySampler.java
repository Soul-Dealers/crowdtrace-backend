package com.souldealers.crowdtracebackend.shared.monitoring;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.health.contributor.HealthContributor;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;

/**
 * Turns the database and S3 health checks into gauges off the scrape path, so a hung dependency can neither stall
 * a Prometheus scrape nor hold the shared scheduler thread for longer than the timeout. A gauge reads NaN until
 * its first sample; a dependency without a health check (S3 when files are kept in memory) has no series.
 */
@Component
@Slf4j
class DependencySampler {
    static final String UP_GAUGE = "crowdtrace.dependency.up";
    static final String SAMPLED_AT_GAUGE = "crowdtrace.monitoring.sampled_at";
    private static final List<String> DEPENDENCIES = List.of("db", "s3");

    private final Map<String, HealthIndicator> checks = new LinkedHashMap<>();
    private final Map<String, Double> up = new java.util.concurrent.ConcurrentHashMap<>();
    private final Clock clock;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newCachedThreadPool(Thread.ofPlatform()
            .name("dependency-check-", 0).daemon(true).factory());
    private volatile double sampledAt = Double.NaN;

    @Autowired
    DependencySampler(HealthContributorRegistry health, MeterRegistry meters, Clock clock,
                      @Value("${crowdtrace.monitoring.check-timeout:5s}") Duration timeout) {
        this.clock = clock;
        this.timeout = timeout;
        for (String name : DEPENDENCIES) {
            HealthContributor contributor = health.getContributor(name);
            if (contributor instanceof HealthIndicator indicator) {
                checks.put(name, indicator);
                up.put(name, Double.NaN);
                Gauge.builder(UP_GAUGE, up, values -> values.get(name)).tag("dependency", name)
                        .description("1 if the dependency answered its last health check, 0 if not")
                        .register(meters);
            }
        }
        Gauge.builder(SAMPLED_AT_GAUGE, this, sampler -> sampler.sampledAt)
                .description("Epoch seconds of the last dependency sample").register(meters);
    }

    @Scheduled(fixedDelayString = "${crowdtrace.monitoring.sample-interval:PT30S}")
    void sample() {
        checks.forEach((name, check) -> up.put(name, isUp(name, check) ? 1.0 : 0.0));
        sampledAt = clock.instant().getEpochSecond();
    }

    private boolean isUp(String name, HealthIndicator check) {
        Future<Status> status = executor.submit(() -> check.health(false).getStatus());
        try {
            return Status.UP.equals(status.get(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            status.cancel(true);
            log.warn("Dependency health check timed out: dependency={}", name);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception e) {
            log.warn("Dependency health check failed: dependency={} error={}", name, e.getClass().getSimpleName());
            return false;
        }
    }
}
