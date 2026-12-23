package com.souldealers.lastseen.modules.notification;

import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.time.LocalDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class LifecycleEventContractTest {
    private static final LocalDateTime OCCURRED_AT = LocalDateTime.of(2026, 10, 14, 12, 30);

    @Test
    void eventRecordsHaveExactlyTheSpecifiedComponents() {
        assertComponents(CaseStatusChangedEvent.class,
                "eventId", "caseId", "reporterId", "fromStatus", "toStatus", "actorKind", "occurredAt");
        assertComponents(CaseEditDecidedEvent.class, "eventId", "caseId", "reporterId", "approved");
        assertComponents(CaseTakenDownEvent.class, "eventId", "caseId", "reporterId", "occurredAt");
        assertComponents(CaseRestoredEvent.class, "eventId", "caseId", "reporterId", "occurredAt");
    }

    @Test
    void factoriesUseStableEventIdsDerivedFromAuditIds() {
        assertThat(CaseStatusChangedEvent.of(3L, 2L, 4L, NotifiedCaseStatus.MISSING,
                NotifiedCaseStatus.FOUND_SAFE, CaseStatusChangedEvent.ActorKind.REPORTER, OCCURRED_AT)
                .eventId()).isEqualTo("case-status:3");
        assertThat(CaseEditDecidedEvent.of(1L, 2L, 3L, true).eventId())
                .isEqualTo("case-edit:1");
        assertThat(CaseTakenDownEvent.of(1L, 2L, 3L, OCCURRED_AT).eventId())
                .isEqualTo("case-takedown:1");
        assertThat(CaseRestoredEvent.of(1L, 2L, 3L, OCCURRED_AT).eventId())
                .isEqualTo("case-restore:1");
    }

    private static void assertComponents(Class<?> eventType, String... expected) {
        assertThat(Arrays.stream(eventType.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly(expected);
    }
}
