package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseSightingFiles;
import com.souldealers.crowdtracebackend.modules.casefile.SignedFileUrl;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.ConflictException;
import com.souldealers.crowdtracebackend.shared.NotFoundException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

import static com.souldealers.crowdtracebackend.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
public class CaseSightingFilesImpl implements CaseSightingFiles {
    private static final String FILE_NOT_FOUND = "File not found";

    private final CaseRecordRepository caseRepository;
    private final CaseFileRepository fileRepository;
    private final CaseFileAccessServiceImpl access;
    private final Clock clock;

    @Override
    @Transactional
    public void attach(long caseId, long uploaderId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty() || fileIds.stream().anyMatch(id -> id == null || id <= 0)
                || new HashSet<>(fileIds).size() != fileIds.size()) {
            throw new ValidationException("File ids must be non-empty, non-null, positive and distinct");
        }
        if (!caseRepository.existsById(caseId)) {
            throw new NotFoundException(CASE_NOT_FOUND);
        }
        List<CaseFile> files = fileRepository.findAllByIdInOrderByIdAsc(fileIds);
        if (files.size() != fileIds.size() || files.stream().anyMatch(file ->
                file.getUploadedBy() != uploaderId || file.getDeletedAt() != null || file.getCaseId() != null)) {
            throw new NotFoundException(FILE_NOT_FOUND);
        }
        if (files.stream().anyMatch(file -> file.getPurpose() != CaseFilePurpose.SIGHTING_PHOTO)) {
            throw new ValidationException("File purpose is not allowed for this attachment");
        }
        LocalDateTime attachedAt = LocalDateTime.now(clock);
        files.forEach(file -> file.attachTo(caseId, attachedAt));
    }

    @Override
    @Transactional(readOnly = true)
    public SignedFileUrl familyPhotoUrl(long caseId, long fileId) {
        CaseFile file = fileRepository.findByIdAndCaseIdAndDeletedAtIsNull(fileId, caseId)
                .filter(found -> found.getPurpose() == CaseFilePurpose.SIGHTING_PHOTO)
                .orElseThrow(() -> new NotFoundException(FILE_NOT_FOUND));
        return access.signForFamily(file);
    }
}
