package com.souldealers.lastseen.modules.casefile.internal.edit;

import com.souldealers.lastseen.modules.casefile.CaseEditResponse;
import com.souldealers.lastseen.modules.casefile.CaseEditService;
import com.souldealers.lastseen.modules.casefile.CaseEditStatus;
import com.souldealers.lastseen.modules.casefile.CaseEditSummaryResponse;
import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.casefile.CaseSubmittedEvent;
import com.souldealers.lastseen.modules.casefile.EditCaseRequest;
import com.souldealers.lastseen.modules.casefile.ReporterCaseResponse;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.casefile.internal.CasePageRequests;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseEdit;
import com.souldealers.lastseen.modules.casefile.internal.model.CaseRecord;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseEditRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.lastseen.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.lastseen.modules.identity.ActorLookup;
import com.souldealers.lastseen.modules.identity.ActorView;
import com.souldealers.lastseen.modules.notification.CaseEditDecidedEvent;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.shared.ConflictException;
import com.souldealers.lastseen.shared.NotFoundException;
import com.souldealers.lastseen.shared.PagedResponse;
import com.souldealers.lastseen.shared.ValidationException;
import com.souldealers.lastseen.shared.audit.AuditAction;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditActorRole;
import com.souldealers.lastseen.shared.audit.AuditMetadata;
import com.souldealers.lastseen.shared.audit.AuditRecorder;
import com.souldealers.lastseen.shared.audit.AuditedOperation;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.souldealers.lastseen.shared.CustomMessages.CASE_NOT_FOUND;

/** Every write locks the case row first, so an edit, a decision and a takedown never interleave. */
@Service
@RequiredArgsConstructor
public class CaseEditServiceImpl implements CaseEditService {
    private static final int MAX_NOTE = 2000;

    private final ActorLookup actorLookup;
    private final CaseRecordRepository cases;
    private final CaseEditRepository edits;
    private final CaseFileRepository files;
    private final CasePhotoSet photos;
    private final CaseQueryService caseQueries;
    private final AuditRecorder auditRecorder;
    private final ApplicationEventPublisher events;
    private final EntityManager entityManager;
    private final Clock clock;

    @Override
    @Transactional
    @AuditedOperation(AuditAction.CASE_EDITED)
    public ReporterCaseResponse edit(String reporterEmail, Long caseId, EditCaseRequest request) {
        ActorView actor = actorLookup.byEmail(reporterEmail);
        CaseRecord record = cases.findOwnedByIdForUpdate(caseId, actor.userId())
                .orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        if (record.getReviewStatus() == ReviewStatus.REJECTED || record.getReviewStatus() == ReviewStatus.TAKEN_DOWN) {
            throw new ConflictException("This case can no longer be edited");
        }
        if (record.getVersion() != request.expectedCaseVersion()) {
            throw new ConflictException("Case has changed since it was opened");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (record.getReviewStatus() == ReviewStatus.APPROVED) {
            propose(record, request, now);
        } else {
            CaseEdit change = CaseEdit.pending(caseId);
            change.propose(request, now);
            apply(record, change, now);
        }
        edits.flush();
        auditRecorder.record(auditActor(actor), AuditAction.CASE_EDITED, caseId,
                AuditMetadata.none(AuditAction.CASE_EDITED));
        return caseQueries.getOwnCase(caseId, actor.userId());
    }

    /** Going back to exactly what is public withdraws the waiting edit instead of asking a moderator to check it. */
    private void propose(CaseRecord record, EditCaseRequest request, LocalDateTime now) {
        photos.require(record, request.photoFileIds());
        Optional<CaseEdit> waiting = edits.findByCaseIdAndStatus(record.getId(), CaseEditStatus.PENDING);
        List<Long> dropped = waiting.map(CaseEdit::getPhotoIds).orElse(List.of()).stream()
                .filter(id -> !request.photoFileIds().contains(id)).toList();
        CaseEdit edit = waiting.orElseGet(() -> CaseEdit.pending(record.getId()));
        edit.propose(request, now);
        if (matches(record, edit)) {
            if (waiting.isEmpty()) {
                throw new ValidationException("Nothing was changed");
            }
            edits.delete(edit);
        } else {
            edits.save(edit);
        }
        photos.discardUploads(dropped, now);
    }

    private boolean matches(CaseRecord c, CaseEdit e) {
        return c.getFullName().equals(e.getFullName()) && c.getAge() == e.getAge() && c.getGender() == e.getGender()
                && c.getLastSeenDate().equals(e.getLastSeenDate()) && c.getRegion() == e.getRegion()
                && c.getLastSeenLocation().equals(e.getLastSeenLocation())
                && c.getPhysicalDescription().equals(e.getPhysicalDescription())
                && c.getClothing().equals(e.getClothing()) && c.getCircumstances().equals(e.getCircumstances())
                && c.getPublicContactNumber().equals(e.getPublicContactNumber())
                && c.getAdditionalContactNumbers().equals(e.getAdditionalContactNumbers())
                && files.findPublicPhotoIds(c.getId()).stream().sorted().toList()
                        .equals(e.getPhotoIds().stream().sorted().toList());
    }

    private void apply(CaseRecord record, CaseEdit edit, LocalDateTime now) {
        boolean recheckDuplicates = !record.getFullName().equals(edit.getFullName())
                || !record.getLastSeenDate().equals(edit.getLastSeenDate());
        record.setFullName(edit.getFullName());
        record.setAge(edit.getAge());
        record.setPriorityMinor(edit.getAge() < 18);
        record.setGender(edit.getGender());
        record.setLastSeenDate(edit.getLastSeenDate());
        record.setRegion(edit.getRegion());
        record.setLastSeenLocation(edit.getLastSeenLocation());
        record.setPhysicalDescription(edit.getPhysicalDescription());
        record.setClothing(edit.getClothing());
        record.setCircumstances(edit.getCircumstances());
        record.setPublicContactNumber(edit.getPublicContactNumber());
        record.setAdditionalContactNumbers(edit.getAdditionalContactNumbers());
        if (photos.apply(record, edit.getPhotoIds(), now)) {
            // Photos live in their own table; bump the case so a moderator's stale decision gets a 409.
            entityManager.lock(record, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        if (recheckDuplicates) {
            events.publishEvent(new CaseSubmittedEvent(record.getId()));
        }
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresModerator
    public PagedResponse<CaseEditSummaryResponse> listPending(Pageable pageable) {
        return PagedResponse.from(edits.findWaiting(CasePageRequests.fixed(pageable)));
    }

    @Override
    @Transactional(readOnly = true)
    @RequiresModerator
    public CaseEditResponse findPending(Long caseId) {
        return edits.findByCaseIdAndStatus(caseId, CaseEditStatus.PENDING).map(CaseEditMapper::toResponse)
                .orElse(null);
    }

    @Override
    @Transactional
    @RequiresModerator
    @AuditedOperation(AuditAction.CASE_EDIT_APPROVED)
    public void approve(String moderatorEmail, Long caseId, Long editId, long expectedEditVersion) {
        decide(moderatorEmail, caseId, editId, expectedEditVersion, null, true);
    }

    @Override
    @Transactional
    @RequiresModerator
    @AuditedOperation(AuditAction.CASE_EDIT_REJECTED)
    public void reject(String moderatorEmail, Long caseId, Long editId, long expectedEditVersion, String note) {
        String stripped = note == null ? "" : note.strip();
        if (stripped.isEmpty() || stripped.length() > MAX_NOTE) {
            throw new ValidationException("A note of at most " + MAX_NOTE + " characters is required");
        }
        decide(moderatorEmail, caseId, editId, expectedEditVersion, stripped, false);
    }

    private void decide(String moderatorEmail, Long caseId, Long editId, long expectedEditVersion, String note,
                        boolean approved) {
        ActorView actor = actorLookup.byEmail(moderatorEmail);
        CaseRecord record = cases.findByIdForUpdate(caseId)
                .orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        if (record.getReporterId().equals(actor.userId())) {
            throw new AccessDeniedException("Moderators cannot review their own case");
        }
        if (record.getReviewStatus() != ReviewStatus.APPROVED) {
            throw new ConflictException("Only an approved case's edit can be decided");
        }
        CaseEdit edit = edits.findByCaseIdAndStatus(caseId, CaseEditStatus.PENDING)
                .filter(waiting -> waiting.getId().equals(editId) && waiting.getVersion() == expectedEditVersion)
                .orElseThrow(() -> new ConflictException("This edit has changed since it was opened"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (approved) {
            apply(record, edit, now);
        } else {
            photos.discardUploads(edit.getPhotoIds(), now);
        }
        edit.decide(approved ? CaseEditStatus.APPROVED : CaseEditStatus.REJECTED, actor.userId(), note, now);
        edits.flush();
        AuditAction action = approved ? AuditAction.CASE_EDIT_APPROVED : AuditAction.CASE_EDIT_REJECTED;
        long auditId = auditRecorder.record(auditActor(actor), action, caseId,
                AuditMetadata.of(action).put("editId", editId).build());
        events.publishEvent(CaseEditDecidedEvent.of(auditId, caseId, record.getReporterId(), approved));
    }

    private static AuditActor auditActor(ActorView actor) {
        return AuditActor.user(actor.userId(), switch (actor.role()) {
            case REGISTERED_USER -> AuditActorRole.REGISTERED_USER;
            case MODERATOR -> AuditActorRole.MODERATOR;
            case SUPER_ADMIN -> AuditActorRole.SUPER_ADMIN;
        });
    }
}
