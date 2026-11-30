package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseRecord;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseSensitiveDetailsRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditMetadata;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Deletes one case's sensitive profile and marks its police reports deleted, in one transaction. Storage objects
 * are removed later by the run's sweep, after this commits.
 */
@Component
@RequiredArgsConstructor
public class CaseSensitiveDataCleaner {
    private final CaseRecordRepository caseRepository;
    private final CaseFileRepository fileRepository;
    private final CaseSensitiveDetailsRepository detailsRepository;
    private final AuditRecorder auditRecorder;
    private final Clock clock;

    /** Returns false, writing nothing, when the case is gone, already cleaned or no longer eligible. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public boolean clean(long caseId, RetentionCutoffs cutoffs) {
        CaseRecord record = caseRepository.findByIdForUpdate(caseId).orElse(null);
        // Re-checked under the lock: a reopen or restore that committed after selection wins.
        if (record == null || record.getSensitiveDataDeletedAt() != null
                || !caseRepository.isRetentionEligible(caseId, cutoffs.resolvedBefore(), cutoffs.takenDownBefore(),
                        cutoffs.rejectedBefore())) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<CaseFile> reports = fileRepository.findByCaseIdAndPurposeAndDeletedAtIsNull(caseId,
                CaseFilePurpose.REPORT);
        reports.forEach(report -> report.markDeleted(now));
        boolean detailsDeleted = detailsRepository.existsById(caseId);
        if (detailsDeleted) {
            detailsRepository.deleteById(caseId);
        }
        record.setSensitiveDataDeletedAt(now);
        caseRepository.flush();

        for (CaseFile report : reports) {
            auditRecorder.record(AuditActor.system(), AuditAction.RETENTION_CASE_FILE_DELETED, report.getId(),
                    AuditMetadata.of(AuditAction.RETENTION_CASE_FILE_DELETED).put("caseId", caseId).build());
        }
        auditRecorder.record(AuditActor.system(), AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED, caseId,
                AuditMetadata.of(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED)
                        .put("filesDeleted", reports.size()).put("detailsDeleted", detailsDeleted).build());
        return true;
    }
}
