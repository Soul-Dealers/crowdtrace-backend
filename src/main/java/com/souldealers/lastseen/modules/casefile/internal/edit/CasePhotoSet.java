package com.souldealers.lastseen.modules.casefile.internal.edit;

import com.souldealers.lastseen.modules.casefile.CaseFilePurpose;
import com.souldealers.lastseen.modules.casefile.internal.files.CaseFileProperties;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseFile;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.shared.ConflictException;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

/** Checks and applies a case's complete photo list. The caller holds the case lock. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class CasePhotoSet {
    private final CaseFileRepository files;
    private final CaseFileProperties properties;

    /** Every photo must already be on this case, or be the reporter's own upload that is not on any case yet. */
    List<CaseFile> require(CaseRecord record, List<Long> photoIds) {
        if (new HashSet<>(photoIds).size() != photoIds.size()) {
            throw new ValidationException("Photo ids must be distinct");
        }
        if (photoIds.size() > properties.getMaxPhotosPerCase()) {
            throw new ValidationException("Case photo limit exceeded");
        }
        if (photoIds.isEmpty()) {
            return List.of();
        }
        List<CaseFile> found = files.findAllByIdInOrderByIdAsc(photoIds);
        if (found.size() != photoIds.size() || found.stream().anyMatch(file -> file.getDeletedAt() != null
                || file.getCaseId() == null && !record.getReporterId().equals(file.getUploadedBy()))) {
            throw new NotFoundException("File not found");
        }
        if (found.stream().anyMatch(file -> file.getCaseId() != null && !file.getCaseId().equals(record.getId()))) {
            throw new ConflictException("File is already attached to a case");
        }
        if (found.stream().anyMatch(file -> file.getPurpose() != CaseFilePurpose.PHOTO)) {
            throw new ValidationException("File purpose is not allowed for this attachment");
        }
        return found;
    }

    /** Attaches the new photos and deletes the ones left out. Returns whether anything changed. */
    boolean apply(CaseRecord record, List<Long> photoIds, LocalDateTime at) {
        List<CaseFile> added = require(record, photoIds).stream().filter(file -> file.getCaseId() == null).toList();
        List<CaseFile> removed = files.findByCaseIdAndPurposeAndDeletedAtIsNull(record.getId(), CaseFilePurpose.PHOTO)
                .stream().filter(file -> !photoIds.contains(file.getId())).toList();
        added.forEach(file -> file.attachTo(record.getId(), at));
        removed.forEach(file -> file.markDeleted(at));
        return !added.isEmpty() || !removed.isEmpty();
    }

    /** Deletes uploads that only a dropped proposal used; the retention sweep then removes them from storage. */
    void discardUploads(Collection<Long> photoIds, LocalDateTime at) {
        if (photoIds.isEmpty()) {
            return;
        }
        files.findAllByIdInOrderByIdAsc(List.copyOf(photoIds)).stream()
                .filter(file -> file.getCaseId() == null && file.getDeletedAt() == null)
                .forEach(file -> file.markDeleted(at));
    }
}
