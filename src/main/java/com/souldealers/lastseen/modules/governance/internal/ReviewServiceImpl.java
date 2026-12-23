package com.souldealers.lastseen.modules.governance.internal;

import com.souldealers.lastseen.modules.casefile.AdminCaseSummaryResponse;
import com.souldealers.lastseen.modules.casefile.CaseQueryService;
import com.souldealers.lastseen.modules.casefile.CaseReviewDecision;
import com.souldealers.lastseen.modules.casefile.CaseReviewMutationService;
import com.souldealers.lastseen.modules.casefile.CaseReviewQueueQuery;
import com.souldealers.lastseen.modules.casefile.CaseReviewTransition;
import com.souldealers.lastseen.modules.casefile.ReviewStatus;
import com.souldealers.lastseen.modules.governance.ApproveCaseRequest;
import com.souldealers.lastseen.modules.governance.CaseReviewDecisionResponse;
import com.souldealers.lastseen.modules.governance.RejectCaseRequest;
import com.souldealers.lastseen.modules.governance.ReviewCaseDetailResponse;
import com.souldealers.lastseen.modules.governance.ReviewQueueFilter;
import com.souldealers.lastseen.modules.governance.ReviewService;
import com.souldealers.lastseen.modules.governance.internal.model.CaseReview;
import com.souldealers.lastseen.modules.governance.internal.repository.CaseReviewRepository;
import com.souldealers.lastseen.modules.identity.ActorLookup;
import com.souldealers.lastseen.modules.identity.ActorView;
import com.souldealers.lastseen.modules.identity.RequiresModerator;
import com.souldealers.lastseen.modules.identity.UserRoles;
import com.souldealers.lastseen.modules.notification.CaseReviewDecidedEvent;
import com.souldealers.lastseen.shared.PagedResponse;
import com.souldealers.lastseen.shared.ValidationException;
import com.souldealers.lastseen.shared.audit.AuditAction;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditActorRole;
import com.souldealers.lastseen.shared.audit.AuditMetadata;
import com.souldealers.lastseen.shared.audit.AuditRecorder;
import com.souldealers.lastseen.shared.audit.AuditedOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Queue and detail are read-only. One transaction per decision: transition the locked case, append the review,
 * audit it, publish the reporter event. Any failure rolls all four back. Annotations sit on the concrete methods
 * because the audit aspect matches the target method, not the interface.
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {
    private final ActorLookup actorLookup;
    private final CaseReviewMutationService caseReviews;
    private final CaseQueryService caseQueries;
    private final CaseReviewRepository reviewRepository;
    private final AuditRecorder auditRecorder;
    private final ApplicationEventPublisher events;
    private final ReviewDetailSnapshot snapshot;
    private final ReviewDetailAudit detailAudit;

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<AdminCaseSummaryResponse> listQueue(ReviewQueueFilter filter, Pageable pageable) {
        return caseQueries.listReviewQueue(filter == null ? CaseReviewQueueQuery.allPending() : filter.toQuery(),
                pageable);
    }

    /**
     * No transaction here: the snapshot commits and releases its connection, then the view is audited in its own
     * transaction, so a load never holds two connections. An unknown case throws before anything is written, and
     * the details are returned only after the audit has committed.
     */
    @Override
    @RequiresModerator
    public ReviewCaseDetailResponse getCaseDetail(String actorEmail, Long caseId) {
        ReviewCaseDetailResponse detail = snapshot.read(caseId);
        detailAudit.recordView(actorEmail, caseId);
        return detail;
    }

    @Override
    @Transactional
    @AuditedOperation(AuditAction.CASE_APPROVED)
    public CaseReviewDecisionResponse approve(String actorEmail, Long caseId, ApproveCaseRequest request) {
        if (request == null) {
            throw missingVersion();
        }
        return decide(actorEmail, caseId, request.expectedCaseVersion(), CaseReviewDecision.APPROVED,
                ReviewNotes.optional(request.reviewNotes()), AuditAction.CASE_APPROVED);
    }

    @Override
    @Transactional
    @AuditedOperation(AuditAction.CASE_REJECTED)
    public CaseReviewDecisionResponse reject(String actorEmail, Long caseId, RejectCaseRequest request) {
        if (request == null) {
            throw missingVersion();
        }
        return decide(actorEmail, caseId, request.expectedCaseVersion(), CaseReviewDecision.REJECTED,
                ReviewNotes.required(request.reviewNotes()), AuditAction.CASE_REJECTED);
    }

    private CaseReviewDecisionResponse decide(String actorEmail, Long caseId, Long expectedCaseVersion,
                                              CaseReviewDecision decision, String notes, AuditAction action) {
        if (expectedCaseVersion == null || expectedCaseVersion < 0) {
            throw missingVersion();
        }
        ActorView actor = actorLookup.byEmail(actorEmail);
        CaseReviewTransition transition = caseReviews.decide(caseId, expectedCaseVersion, decision, actor.userId());
        ReviewStatus status = decision == CaseReviewDecision.APPROVED ? ReviewStatus.APPROVED : ReviewStatus.REJECTED;
        CaseReview review = reviewRepository.saveAndFlush(
                CaseReview.create(transition.caseId(), actor.userId(), status, notes, transition.decidedAt()));

        auditRecorder.record(AuditActor.user(actor.userId(), auditRole(actor.role())), action, transition.caseId(),
                AuditMetadata.of(action).put("reviewId", review.id()).build());
        events.publishEvent(CaseReviewDecidedEvent.of(transition.reporterId(), transition.caseId(), review.id(),
                CaseReviewDecidedEvent.Decision.valueOf(decision.name()), transition.decidedAt()));

        return new CaseReviewDecisionResponse(review.id(), transition.caseId(), status, transition.caseVersion(),
                actor.userId(), notes, transition.decidedAt());
    }

    /** Mirrors identity's AuditRoleMapper, which is internal to identity. */
    static AuditActorRole auditRole(UserRoles role) {
        return switch (role) {
            case REGISTERED_USER -> AuditActorRole.REGISTERED_USER;
            case MODERATOR -> AuditActorRole.MODERATOR;
            case SUPER_ADMIN -> AuditActorRole.SUPER_ADMIN;
        };
    }

    private static ValidationException missingVersion() {
        return new ValidationException("expectedCaseVersion is required and must not be negative");
    }
}
