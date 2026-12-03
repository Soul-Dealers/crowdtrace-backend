package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SqlProvider;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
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

    private final java.util.Map<String, Object> rows = new java.util.HashMap<>();
    private final java.util.List<Integer> timeouts = new java.util.ArrayList<>();

    /** Answers the sampling queries by their SQL, running each statement creator to see its query timeout. */
    @SuppressWarnings("unchecked")
    private void latest(String outcome) throws Exception {
        rows.put("outcome", outcome);
        rows.put("finished", Timestamp.valueOf(SUCCESS));
        when(jdbc.query(any(PreparedStatementCreator.class), any(RowMapper.class))).thenAnswer(call -> {
            PreparedStatementCreator creator = call.getArgument(0);
            Connection connection = mock(Connection.class);
            PreparedStatement statement = mock(PreparedStatement.class);
            when(connection.prepareStatement(anyString())).thenReturn(statement);
            creator.createPreparedStatement(connection);
            ArgumentCaptor<Integer> timeout = ArgumentCaptor.forClass(Integer.class);
            verify(statement).setQueryTimeout(timeout.capture());
            timeouts.add(timeout.getValue());
            String sql = ((SqlProvider) creator).getSql();
            return List.of(sql.contains("MAX(finished_at)") ? rows.get("finished") : rows.get("outcome"));
        });
    }

    @Test
    void scrapingNeverQueriesAndReadsUnknownBeforeTheFirstRefresh() {
        assertThat(failed()).isNaN();
        assertThat(success()).isNaN();
        verifyNoInteractions(jdbc);
    }

    @Test
    void everySamplingQueryHasAFiveSecondTimeout() throws Exception {
        latest("SUCCEEDED");

        log.refresh();

        assertThat(timeouts).hasSize(2).containsOnly(5);
    }

    @Test
    void gaugesHoldTheLastRefreshUntilTheNext() throws Exception {
        latest("FAILED");
        log.refresh();
        latest("SUCCEEDED");

        assertThat(failed()).isEqualTo(1.0);
        assertThat(success()).isEqualTo(SUCCESS.toEpochSecond(ZoneOffset.UTC));
        log.refresh();
        assertThat(failed()).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDatabaseErrorKeepsTheLastValues() throws Exception {
        latest("FAILED");
        log.refresh();
        when(jdbc.query(any(PreparedStatementCreator.class), any(RowMapper.class)))
                .thenThrow(new DataAccessResourceFailureException("db down"));

        log.refresh();

        assertThat(failed()).isEqualTo(1.0);
        assertThat(success()).isEqualTo(SUCCESS.toEpochSecond(ZoneOffset.UTC));
    }
}
