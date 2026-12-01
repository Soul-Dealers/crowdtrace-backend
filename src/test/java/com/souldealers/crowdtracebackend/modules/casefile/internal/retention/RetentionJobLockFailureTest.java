package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class RetentionJobLockFailureTest {

    @Test
    void noConnectionForTheLockIsARunFailure(CapturedOutput output) throws Exception {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("pool exhausted"));
        CaseRetentionService service = mock(CaseRetentionService.class);
        RetentionRunLog runLog = mock(RetentionRunLog.class);
        RetentionJob job = new RetentionJob(service, runLog, dataSource,
                Clock.fixed(Instant.parse("2030-02-01T03:30:00Z"), ZoneOffset.UTC), new SimpleMeterRegistry(),
                RetentionMode.DELETE);

        job.run();

        assertThat(output.getOut()).contains("Retention run failed").doesNotContain("pool exhausted");
        verify(runLog).record(any(), eq(RetentionMode.DELETE), any(), any(), any(), eq(RetentionRunOutcome.FAILED));
        verifyNoInteractions(service);
    }

    @Test
    void anUnconfirmedLockReleaseEvictsTheConnection() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement tryLock = mock(PreparedStatement.class);
        PreparedStatement unlock = mock(PreparedStatement.class);
        ResultSet acquired = mock(ResultSet.class);
        when(connection.prepareStatement("SELECT pg_try_advisory_lock(?)")).thenReturn(tryLock);
        when(connection.prepareStatement("SELECT pg_advisory_unlock(?)")).thenReturn(unlock);
        when(tryLock.executeQuery()).thenReturn(acquired);
        when(acquired.next()).thenReturn(true);
        when(acquired.getBoolean(1)).thenReturn(true);
        when(unlock.executeQuery()).thenThrow(new SQLException("connection reset"));
        HikariDataSource pool = mock(HikariDataSource.class);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(dataSource.isWrapperFor(HikariDataSource.class)).thenReturn(true);
        when(dataSource.unwrap(HikariDataSource.class)).thenReturn(pool);
        RetentionJob job = new RetentionJob(mock(CaseRetentionService.class), mock(RetentionRunLog.class), dataSource,
                Clock.fixed(Instant.parse("2030-02-01T03:30:00Z"), ZoneOffset.UTC), new SimpleMeterRegistry(),
                RetentionMode.DELETE);

        job.run();

        // Closing would hand the session, still holding the lock, back to the pool.
        verify(pool).evictConnection(connection);
    }
}
