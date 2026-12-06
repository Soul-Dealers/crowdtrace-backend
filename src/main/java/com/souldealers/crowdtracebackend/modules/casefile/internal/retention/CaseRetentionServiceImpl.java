package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionCutoffsView;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionDueCase;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionPreview;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionReason;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.files.StorageKey;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.storage.FileStorage;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Not transactional: each case commits on its own through the cleaner, and storage objects are removed only after
 * their rows are committed as deleted, so the database never points at a missing object.
 */
@Service
@RequiredArgsConstructor
public class CaseRetentionServiceImpl implements CaseRetentionService {
    private static final List<CaseFilePurpose> PRIVATE_PURPOSES = List.of(CaseFilePurpose.REPORT,
            CaseFilePurpose.SIGHTING_PHOTO);
    private static final Logger log = LoggerFactory.getLogger(CaseRetentionServiceImpl.class);

    private final CaseRecordRepository caseRepository;
    private final CaseFileRepository fileRepository;
    private final CaseSensitiveDataCleaner cleaner;
    private final FileStorage storage;
    private final Clock clock;

    @Override
    public void deleteExpiredSensitiveData(RetentionRunCounts counts) {
        RetentionCutoffs cutoffs = RetentionCutoffs.at(LocalDateTime.now(clock));
        List<Long> ids = caseRepository.findRetentionEligibleIds(cutoffs.resolvedBefore(),
                cutoffs.takenDownBefore(), cutoffs.rejectedBefore());
        counts.scanned(ids.size());
        for (Long id : ids) {
            try {
                if (cleaner.clean(id, cutoffs)) {
                    counts.caseCleaned();
                }
            } catch (RuntimeException e) {
                counts.caseFailed();
                log.warn("Retention cleanup failed for case {}: {}", id, e.getClass().getName());
            }
        }
        List<CaseFile> pendingRemoval = PRIVATE_PURPOSES.stream().flatMap(purpose -> fileRepository
                .findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(purpose).stream()).toList();
        for (CaseFile file : pendingRemoval) {
            try {
                storage.delete(StorageKey.parse(file.getStorageKey(), file.getPurpose()));
                fileRepository.markStorageDeleted(file.getId(), LocalDateTime.now(clock));
                counts.objectDeleted();
            } catch (Exception e) {
                counts.objectFailed();
                log.warn("Retention storage removal failed for file {}: {}", file.getId(), e.getClass().getName());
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
        long pending = PRIVATE_PURPOSES.stream()
                .mapToLong(fileRepository::countByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull).sum();
        return new RetentionPreview(new RetentionCutoffsView(cutoffs.resolvedBefore(), cutoffs.takenDownBefore(),
                cutoffs.rejectedBefore()), due, Math.toIntExact(pending));
    }
}
