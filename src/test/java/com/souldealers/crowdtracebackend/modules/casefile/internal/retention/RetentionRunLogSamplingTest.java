package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The gauges are scraped from cached values; only refresh() touches the database. */
class RetentionRunLogSamplingTest {
    private static final LocalDateTime SUCCESS = LocalDateTime.of(2026, 12, 2, 3, 31);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final RetentionRunLog log = new RetentionRunLog(jdbc, meters);

    private double failed() { return meters.get(RetentionRunLog.FAILED_GAUGE).gauge().value(); }
    private double success() { return meters.get(RetentionRunLog.SUCCESS_GAUGE).gauge().value(); }

    private void latest(String outcome) {
        when(jdbc.queryForList(anyString(), eq(String.class))).thenReturn(List.of(outcome));
        when(jdbc.queryForObject(anyString(), eq(Timestamp.class))).thenReturn(Timestamp.valueOf(SUCCESS));
    }

    @Test
    void scrapingNeverQueriesAndReadsUnknownBeforeTheFirstRefresh() {
        assertThat(failed()).isNaN();
        assertThat(success()).isNaN();
        verifyNoInteractions(jdbc);
    }

    @Test
    void gaugesHoldTheLastRefreshUntilTheNext() {
        latest("FAILED");
        log.refresh();
        latest("SUCCEEDED");

        assertThat(failed()).isEqualTo(1.0);
        assertThat(success()).isEqualTo(SUCCESS.toEpochSecond(ZoneOffset.UTC));
        log.refresh();
        assertThat(failed()).isZero();
    }

    @Test
    void aDatabaseErrorKeepsTheLastValues() {
        latest("FAILED");
        log.refresh();
        when(jdbc.queryForList(anyString(), eq(String.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        log.refresh();

        assertThat(failed()).isEqualTo(1.0);
        assertThat(success()).isEqualTo(SUCCESS.toEpochSecond(ZoneOffset.UTC));
    }
}
