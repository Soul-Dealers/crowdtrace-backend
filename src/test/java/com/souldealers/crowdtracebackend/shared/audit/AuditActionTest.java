package com.souldealers.crowdtracebackend.shared.audit;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditActionTest {
    private static final Pattern STORAGE_CODE = Pattern.compile("^[A-Z][A-Z0-9_]*(\\.[A-Z][A-Z0-9_]*)*$");

    @Test
    void actionCodesAreUniqueAndMatchTheStorageConstraint() {
        var codes = new HashSet<String>();

        for (AuditAction action : AuditAction.values()) {
            assertThat(codes.add(action.code())).as("unique action code %s", action.code()).isTrue();
            assertThat(action.code()).matches(STORAGE_CODE).hasSizeLessThanOrEqualTo(64);
        }
    }

    @Test
    void everyActionHasATargetAndSchema() {
        for (AuditAction action : AuditAction.values()) {
            assertThat(action.targetType()).as(action.name()).isNotNull();
            assertThat(action.schema()).as(action.name()).isNotNull();
        }
    }

    @Test
    void targetCodesMatchTheStorageConstraintAndColumnLimit() {
        for (AuditTargetType targetType : AuditTargetType.values()) {
            assertThat(targetType.code()).matches(STORAGE_CODE).hasSizeLessThanOrEqualTo(32);
        }
    }

    @Test
    void retentionFileDeletedRequiresCaseId() {
        assertThat(AuditAction.RETENTION_CASE_FILE_DELETED.code()).isEqualTo("RETENTION.CASE_FILE_DELETED");
        assertThat(AuditAction.RETENTION_CASE_FILE_DELETED.targetType()).isEqualTo(AuditTargetType.CASE_FILE);
        assertThatThrownBy(() -> AuditMetadata.of(AuditAction.RETENTION_CASE_FILE_DELETED).build())
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(AuditMetadata.of(AuditAction.RETENTION_CASE_FILE_DELETED).put("caseId", 7L).build().values())
                .containsEntry("caseId", 7L);
    }

    @Test
    void purgeEventRequiresTheDetailsDeletedFlag() {
        assertThatThrownBy(() -> AuditMetadata.of(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED)
                .put("filesDeleted", 1).build()).isInstanceOf(IllegalArgumentException.class);
        assertThat(AuditMetadata.of(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED)
                .put("filesDeleted", 1).put("detailsDeleted", true).build().values())
                .containsEntry("detailsDeleted", true);
    }
}
