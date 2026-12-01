package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class RetentionCutoffsTest {
    @Test
    void cutoffsAreTwelveMonthsForResolvedAndTakenDownAndSevenDaysForRejected() {
        RetentionCutoffs cutoffs = RetentionCutoffs.at(LocalDateTime.of(2030, 2, 1, 12, 30));
        assertThat(cutoffs.resolvedBefore()).isEqualTo(LocalDateTime.of(2029, 2, 1, 12, 30));
        assertThat(cutoffs.takenDownBefore()).isEqualTo(LocalDateTime.of(2029, 2, 1, 12, 30));
        assertThat(cutoffs.rejectedBefore()).isEqualTo(LocalDateTime.of(2030, 1, 25, 12, 30));
    }
}
