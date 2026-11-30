package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.FileStorage;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CaseRetentionServiceImplTest {
    private final CaseRecordRepository caseRepository = mock(CaseRecordRepository.class);
    private CaseRetentionServiceImpl service;

    @BeforeEach
    void service() {
        service = new CaseRetentionServiceImpl(caseRepository, mock(CaseFileRepository.class),
                mock(CaseSensitiveDataCleaner.class), mock(FileStorage.class),
                Clock.fixed(Instant.parse("2030-02-01T12:30:00Z"), ZoneOffset.UTC));
        when(caseRepository.findRetentionEligibleIds(any(), any(), any())).thenThrow(new IllegalStateException());
    }

    @AfterEach
    void clearMdc() { MDC.clear(); }

    @Test
    void removesTheRunIdWhenSelectionThrows() {
        assertThatThrownBy(service::deleteExpiredSensitiveData).isInstanceOf(IllegalStateException.class);
        assertThat(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)).isNull();
    }

    @Test
    void restoresThePreviousCorrelationIdWhenSelectionThrows() {
        MDC.put(CorrelationIdFilter.CORRELATION_ID_MDC_KEY, "outer");
        assertThatThrownBy(service::deleteExpiredSensitiveData).isInstanceOf(IllegalStateException.class);
        assertThat(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)).isEqualTo("outer");
    }
}
