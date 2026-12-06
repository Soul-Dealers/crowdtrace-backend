package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseQueryService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseSightingFiles;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.SightingCaseView;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFile;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.NotFoundException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CaseSightingFilesTest extends CasePostgresTestSupport {
    @Autowired private CaseSightingFiles sightingFiles;
    @Autowired private CaseQueryService queries;
    @Autowired private CaseRecordRepository cases;
    @Autowired private CaseFileRepository files;

    @Test
    void findSightingCaseReportsOpenOnlyForApprovedMissingCases() {
        long owner = owner();
        long missing = cases.saveAndFlush(aCase(owner).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).approvedAt(at(9)).build()).getId();
        long safe = cases.saveAndFlush(aCase(owner).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.FOUND_SAFE).approvedAt(at(9)).resolvedAt(at(10)).build()).getId();
        long takenDown = cases.saveAndFlush(aCase(owner).reviewStatus(ReviewStatus.TAKEN_DOWN)
                .caseStatus(CaseStatus.MISSING).approvedAt(at(9)).takedownReason("Hoax").takenDownBy(owner)
                .takenDownAt(at(10)).build()).getId();
        long pending = cases.saveAndFlush(aCase(owner).build()).getId();

        assertThat(queries.findSightingCase(missing)).contains(
                new SightingCaseView(missing, owner, true, LocalDate.of(2026, 9, 30)));
        assertThat(queries.findSightingCase(safe)).get().satisfies(view -> assertThat(view.open()).isFalse());
        assertThat(queries.findSightingCase(takenDown)).get().satisfies(view -> assertThat(view.open()).isFalse());
        assertThat(queries.findSightingCase(pending)).isEmpty();
        assertThat(queries.findSightingCase(Long.MAX_VALUE)).isEmpty();
    }

    @Test
    void lockSightingCaseReturnsTheSameViewInsideATransaction() {
        long owner = owner();
        long missing = cases.saveAndFlush(aCase(owner).reviewStatus(ReviewStatus.APPROVED)
                .caseStatus(CaseStatus.MISSING).approvedAt(at(9)).build()).getId();

        assertThat(queries.lockSightingCase(missing)).isEqualTo(queries.findSightingCase(missing)).isPresent();
        assertThat(queries.lockSightingCase(Long.MAX_VALUE)).isEmpty();
    }

    @Test
    void attachRefusesOthersFilesAndWrongPurpose() {
        long owner = owner(), other = owner();
        long caseId = openCase(owner);
        long othersPhoto = upload(other, CaseFilePurpose.SIGHTING_PHOTO);
        long ownPublicPhoto = upload(owner, CaseFilePurpose.PHOTO);

        assertThatThrownBy(() -> sightingFiles.attach(caseId, owner, List.of(othersPhoto)))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> sightingFiles.attach(caseId, owner, List.of(ownPublicPhoto)))
                .isInstanceOf(ValidationException.class);

        assertThat(files.findAllById(List.of(othersPhoto, ownPublicPhoto))).extracting(CaseFile::getCaseId)
                .containsOnlyNulls();
    }

    @Test
    void attachSetsTheCaseButKeepsTheCaseVersion() {
        long owner = owner();
        long caseId = openCase(owner), photo = upload(owner, CaseFilePurpose.SIGHTING_PHOTO);
        long before = cases.findById(caseId).orElseThrow().getVersion();

        sightingFiles.attach(caseId, owner, List.of(photo));
        files.flush();
        cases.flush();

        CaseFile attached = files.findById(photo).orElseThrow();
        assertThat(attached.getCaseId()).isEqualTo(caseId);
        assertThat(attached.getAttachedAt()).isNotNull();
        assertThat(cases.findById(caseId).orElseThrow().getVersion()).isEqualTo(before);
    }

    @Test
    void sightingPhotosNeverReachPublicPhotoIds() {
        long owner = owner();
        long caseId = openCase(owner);
        long publicPhoto = attachedFile(caseId, owner, CaseFilePurpose.PHOTO);
        List<Long> idsBefore = queries.getPublicCase(caseId).photoIds();
        Long thumbBefore = thumbnail(caseId);

        long sightingPhoto = upload(owner, CaseFilePurpose.SIGHTING_PHOTO);
        sightingFiles.attach(caseId, owner, List.of(sightingPhoto));
        files.flush();

        assertThat(idsBefore).containsExactly(publicPhoto);
        assertThat(queries.getPublicCase(caseId).photoIds()).isEqualTo(idsBefore);
        assertThat(thumbnail(caseId)).isEqualTo(thumbBefore).isEqualTo(publicPhoto);
    }

    @Test
    void familyPhotoUrlServesOnlySightingPhotosOfThatCase() {
        long owner = owner();
        long caseId = openCase(owner), otherCase = openCase(owner);
        long publicPhoto = attachedFile(caseId, owner, CaseFilePurpose.PHOTO);
        long othersSighting = attachedFile(otherCase, owner, CaseFilePurpose.SIGHTING_PHOTO);
        long deleted = attachedFile(caseId, owner, CaseFilePurpose.SIGHTING_PHOTO);
        jdbc.update("UPDATE case_files SET deleted_at = now() WHERE id = ?", deleted);

        for (long fileId : List.of(publicPhoto, othersSighting, deleted, Long.MAX_VALUE)) {
            assertThatThrownBy(() -> sightingFiles.familyPhotoUrl(caseId, fileId))
                    .isInstanceOf(NotFoundException.class);
        }
    }

    @Test
    @WithMockUser(authorities = "MODERATOR")
    void adminCaseFilesLeaveOutSightingPhotos() {
        long owner = owner();
        long caseId = openCase(owner);
        long report = attachedFile(caseId, owner, CaseFilePurpose.REPORT);
        attachedFile(caseId, owner, CaseFilePurpose.SIGHTING_PHOTO);

        assertThat(queries.getAdminCase(caseId).files()).extracting(f -> f.id()).containsExactly(report);
    }

    private Long thumbnail(long caseId) {
        return queries.getPublicCaseSummaries(List.of(caseId)).get(caseId).thumbnailPhotoId();
    }

    private long owner() { return user(UUID.randomUUID() + "@example.com"); }

    private long openCase(long owner) {
        return cases.saveAndFlush(aCase(owner).reviewStatus(ReviewStatus.APPROVED).caseStatus(CaseStatus.MISSING)
                .approvedAt(at(9)).build()).getId();
    }

    private long upload(long uploader, CaseFilePurpose purpose) {
        return files.saveAndFlush(CaseFile.builder().uploadedBy(uploader).purpose(purpose)
                .visibility(purpose.visibility()).storageKey(purpose.storagePrefix() + "/" + UUID.randomUUID())
                .contentType("image/jpeg").sizeBytes(10).checksumSha256("a".repeat(64)).build()).getId();
    }

    private long attachedFile(long caseId, long uploader, CaseFilePurpose purpose) {
        long id = upload(uploader, purpose);
        files.findById(id).orElseThrow().attachTo(caseId, at(9));
        files.flush();
        return id;
    }
}
