package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionCutoffsView;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionDueCase;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionPreview;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionReason;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunResult;
import com.souldealers.crowdtracebackend.modules.casefile.internal.files.StorageKey;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.FileStorage;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Not transactional: each case commits on its own through the cleaner, and storage objects are removed only after
 * their rows are committed as deleted, so the database never points at a missing object.
 */
@Service
@RequiredArgsConstructor
public class CaseRetentionServiceImpl implements CaseRetentionService {
    private static final Logger log = LoggerFactory.getLogger(CaseRetentionServiceImpl.class);
    private static final String MDC_KEY = CorrelationIdFilter.CORRELATION_ID_MDC_KEY;

    private final CaseRecordRepository caseRepository;
    private final CaseFileRepository fileRepository;
    private final CaseSensitiveDataCleaner cleaner;
    private final FileStorage storage;
    private final Clock clock;

    @Override
    public RetentionRunResult deleteExpiredSensitiveData() {
        String runId = UUID.randomUUID().toString();
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, runId);
        try {
            RetentionCutoffs cutoffs = RetentionCutoffs.at(LocalDateTime.now(clock));
            List<Long> ids = caseRepository.findRetentionEligibleIds(cutoffs.resolvedBefore(),
                    cutoffs.takenDownBefore(), cutoffs.rejectedBefore());
            int cleaned = 0;
            int failed = 0;
            for (Long id : ids) {
                try {
                    if (cleaner.clean(id, cutoffs)) {
                        cleaned++;
                    }
                } catch (RuntimeException e) {
                    failed++;
                    log.warn("Retention cleanup failed for case {}: {}", id, e.getClass().getName());
                }
            }
            int objectsDeleted = 0;
            int objectsFailed = 0;
            for (CaseFile file : fileRepository.findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(
                    CaseFilePurpose.REPORT)) {
                try {
                    storage.delete(StorageKey.parse(file.getStorageKey(), CaseFilePurpose.REPORT));
                    fileRepository.markStorageDeleted(file.getId(), LocalDateTime.now(clock));
                    objectsDeleted++;
                } catch (Exception e) {
                    objectsFailed++;
                    log.warn("Retention storage removal failed for file {}: {}", file.getId(),
                            e.getClass().getName());
                }
            }
            return new RetentionRunResult(runId, ids.size(), cleaned, failed, objectsDeleted, objectsFailed);
        } finally {
            if (previous == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previous);
            }
        }
    }

    @Override
    public RetentionPreview preview() {
        RetentionCutoffs cutoffs = RetentionCutoffs.at(LocalDateTime.now(clock));
        List<RetentionDueCase> due = caseRepository.findRetentionDue(cutoffs.resolvedBefore(),
                        cutoffs.takenDownBefore(), cutoffs.rejectedBefore()).stream()
                .map(row -> new RetentionDueCase(row.getCaseId(), RetentionReason.valueOf(row.getReason()),
                        row.getDueSince(), row.getHasDetails(), row.getReportFiles()))
                .toList();
        long pending = fileRepository.countByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(
                CaseFilePurpose.REPORT);
        return new RetentionPreview(new RetentionCutoffsView(cutoffs.resolvedBefore(), cutoffs.takenDownBefore(),
                cutoffs.rejectedBefore()), due, Math.toIntExact(pending));
    }
}
