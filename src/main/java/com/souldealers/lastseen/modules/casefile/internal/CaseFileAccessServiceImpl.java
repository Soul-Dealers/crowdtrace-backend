package com.souldealers.lastseen.modules.casefile.internal;

import com.souldealers.lastseen.modules.casefile.CaseFileAccessService;
import com.souldealers.lastseen.modules.casefile.CaseFilePurpose;
import com.souldealers.lastseen.modules.casefile.FileVisibility;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.SignedFileUrl;
import com.souldealers.lastseen.modules.casefile.CaseEditStatus;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseEditRepository;
import com.souldealers.lastseen.modules.casefile.internal.files.StorageKey;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseFile;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.casefile.internal.storage.SignedFileAccess;
import com.souldealers.lastseen.modules.casefile.internal.storage.StoredObject;
import com.souldealers.lastseen.modules.identity.ActorLookup;
import com.souldealers.lastseen.modules.identity.ActorView;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.shared.FileAccessUnavailableException;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.audit.AuditAction;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditActorRole;
import com.souldealers.lastseen.shared.audit.AuditMetadata;
import com.souldealers.lastseen.shared.audit.AuditRecorder;
import com.souldealers.lastseen.shared.audit.AuditedOperation;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

@Service
public class CaseFileAccessServiceImpl implements CaseFileAccessService {
    /** Public photos are fetched right after the redirect; takedown takes effect for new requests immediately. */
    static final Duration PUBLIC_TTL = Duration.ofMinutes(5);
    /** Reviewer links are opened straight away; keep forwarded links useless quickly. */
    static final Duration REVIEWER_TTL = Duration.ofMinutes(1);
    private static final String FILE_NOT_FOUND = "File not found";

    private final CaseFileRepository files;
    private final CaseRecordRepository cases;
    private final CaseEditRepository edits;
    private final ActorLookup actorLookup;
    private final AuditRecorder auditRecorder;
    private final Clock clock;
    private final SignedFileAccess signer;

    public CaseFileAccessServiceImpl(CaseFileRepository files, CaseRecordRepository cases,
            CaseEditRepository edits, ActorLookup actorLookup,
            AuditRecorder auditRecorder, Clock clock, ObjectProvider<SignedFileAccess> signer) {
        this.files = files;
        this.cases = cases;
        this.edits = edits;
        this.actorLookup = actorLookup;
        this.auditRecorder = auditRecorder;
        this.clock = clock;
        this.signer = signer.getIfAvailable();
    }

    @Override
    @Transactional(readOnly = true)
    public SignedFileUrl publicPhotoUrl(Long caseId, Long fileId) {
        CaseFile file = cases.findByIdAndReviewStatus(caseId, ReviewStatus.APPROVED)
                .flatMap(approved -> files.findByIdAndCaseIdAndDeletedAtIsNull(fileId, caseId))
                .filter(found -> found.getPurpose() == CaseFilePurpose.PHOTO
                        && found.getVisibility() == FileVisibility.PUBLIC)
                .orElseThrow(() -> new NotFoundException(FILE_NOT_FOUND));
        return sign(file, PUBLIC_TTL, false);
    }

    @Override
    @Transactional
    @RequiresModerator
    @AuditedOperation(AuditAction.CASE_FILE_PRIVATE_ACCESS_GRANTED)
    public SignedFileUrl reviewerFileUrl(String actorEmail, Long caseId, Long fileId, boolean inline) {
        ActorView actor = actorLookup.byEmail(actorEmail);
        CaseFile file = files.findByIdAndCaseIdAndDeletedAtIsNull(fileId, caseId)
                .or(() -> proposedPhoto(caseId, fileId))
                .orElseThrow(() -> new NotFoundException(FILE_NOT_FOUND));
        SignedFileUrl url = sign(file, REVIEWER_TTL, inline);
        auditRecorder.record(auditActor(actor), AuditAction.CASE_FILE_PRIVATE_ACCESS_GRANTED, file.getId(),
                AuditMetadata.of(AuditAction.CASE_FILE_PRIVATE_ACCESS_GRANTED).put("caseId", caseId).build());
        return url;
    }

    @Override
    @Transactional
    @AuditedOperation(AuditAction.VERIFICATION_EVIDENCE_VIEWED)
    public SignedFileUrl verificationEvidenceUrl(String actorEmail, Long requestId, Long fileId, boolean inline) {
        ActorView actor = actorLookup.byEmail(actorEmail);
        CaseFile file = files.findById(fileId)
                .filter(found -> found.getPurpose() == CaseFilePurpose.VERIFICATION_EVIDENCE
                        && found.getDeletedAt() == null)
                .orElseThrow(() -> new NotFoundException(FILE_NOT_FOUND));
        SignedFileUrl url = sign(file, REVIEWER_TTL, inline);
        auditRecorder.record(auditActor(actor), AuditAction.VERIFICATION_EVIDENCE_VIEWED, requestId,
                AuditMetadata.none(AuditAction.VERIFICATION_EVIDENCE_VIEWED));
        return url;
    }

    /** A new photo in the case's waiting edit; it is not attached to the case until the edit is accepted. */
    private Optional<CaseFile> proposedPhoto(Long caseId, Long fileId) {
        return edits.findByCaseIdAndStatus(caseId, CaseEditStatus.PENDING)
                .filter(edit -> edit.getPhotoIds().contains(fileId))
                .flatMap(edit -> files.findById(fileId))
                .filter(file -> file.getCaseId() == null && file.getDeletedAt() == null);
    }

    @Override
    @Transactional(readOnly = true)
    public SignedFileUrl ownPhotoUrl(String reporterEmail, Long caseId, Long fileId) {
        Long reporterId = actorLookup.byEmail(reporterEmail).userId();
        CaseFile file = cases.findByIdAndReporterId(caseId, reporterId)
                .flatMap(own -> files.findByIdAndCaseIdAndDeletedAtIsNull(fileId, caseId)
                        .or(() -> proposedPhoto(caseId, fileId)))
                .filter(found -> found.getPurpose() == CaseFilePurpose.PHOTO)
                .orElseThrow(() -> new NotFoundException(FILE_NOT_FOUND));
        return sign(file, PUBLIC_TTL, true);
    }

    /** Inline link for the family reading a sighting photo; same lifetime as a reviewer link. */
    public SignedFileUrl signForFamily(CaseFile file) {
        return sign(file, REVIEWER_TTL, true);
    }

    @Override
    public boolean signedAccessAvailable() {
        return signer != null;
    }

    private SignedFileUrl sign(CaseFile file, Duration ttl, boolean inline) {
        if (signer == null) {
            throw new FileAccessUnavailableException("File downloads are not available");
        }
        StoredObject object = new StoredObject(StorageKey.parse(file.getStorageKey(), file.getPurpose()),
                file.getVisibility(), file.getContentType(), file.getSizeBytes(), file.getChecksumSha256());
        return new SignedFileUrl(signer.signedDownloadUrl(object, ttl, inline), clock.instant().plus(ttl));
    }

    private static AuditActor auditActor(ActorView actor) {
        return AuditActor.user(actor.userId(), switch (actor.role()) {
            case REGISTERED_USER -> AuditActorRole.REGISTERED_USER;
            case MODERATOR -> AuditActorRole.MODERATOR;
            case SUPER_ADMIN -> AuditActorRole.SUPER_ADMIN;
        });
    }
}
