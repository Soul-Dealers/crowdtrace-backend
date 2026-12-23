package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.CaseFilePurpose;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseFile;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.identity.VerificationEvidenceFiles;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class VerificationEvidenceFilesImpl implements VerificationEvidenceFiles {
    private final CaseFileRepository files;

    @Override
    @Transactional(readOnly = true)
    public String requireOwnUpload(long userId, long fileId) {
        CaseFile file = files.findById(fileId)
                .filter(found -> found.getUploadedBy() == userId && found.getDeletedAt() == null)
                .orElseThrow(() -> new NotFoundException("File not found"));
        if (file.getPurpose() != CaseFilePurpose.VERIFICATION_EVIDENCE) {
            throw new ValidationException("File purpose is not allowed for this attachment");
        }
        return file.getContentType();
    }
}
