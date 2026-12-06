package com.souldealers.crowdtracebackend.modules.casefile.internal.feature;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureResponse;
import com.souldealers.crowdtracebackend.modules.casefile.CaseFeatureService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.FeatureCaseRequest;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.lifecycle.LifecycleText;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFeature;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseRecord;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFeatureRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.modules.identity.ActorLookup;
import com.souldealers.crowdtracebackend.modules.identity.ActorView;
import com.souldealers.crowdtracebackend.modules.identity.RequiresSuperAdmin;
import com.souldealers.crowdtracebackend.shared.ConflictException;
import com.souldealers.crowdtracebackend.shared.NotFoundException;
import com.souldealers.crowdtracebackend.shared.ValidationException;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditActorRole;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.souldealers.crowdtracebackend.shared.CustomMessages.CASE_NOT_FOUND;

@Service
@RequiredArgsConstructor
public class CaseFeatureServiceImpl implements CaseFeatureService {
    static final int MAX_REASON = 200;
    /** Serializes featuring across cases so two requests cannot both take the last slot. */
    private static final long SLOT_LOCK = 0x4354303430L; // "CT040"

    private final ActorLookup actorLookup;
    private final CaseRecordRepository cases;
    private final CaseFeatureRepository features;
    private final CaseFeatureWriter writer;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Override
    @Transactional
    @RequiresSuperAdmin
    public CaseFeatureResponse feature(String actorEmail, Long caseId, FeatureCaseRequest request) {
        if (request == null) throw new ValidationException("Reason is required");
        String reason = LifecycleText.normalize(request.reason(), "Reason", MAX_REASON);
        AuditActor actor = auditActor(actorLookup.byEmail(actorEmail));
        // The same row lock the lifecycle takes, so a status change cannot slip between this check and the write.
        CaseRecord record = cases.findByIdForUpdate(caseId).orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        if (record.getReviewStatus() != ReviewStatus.APPROVED || record.getCaseStatus() != CaseStatus.MISSING) {
            throw new ConflictException("Only an approved missing case can be featured");
        }
        // Before reading the clock: a renewal that straddles another grant's expiry must not let a concurrent
        // feature see a free slot while this one still holds it.
        jdbc.execute("SELECT pg_advisory_xact_lock(" + SLOT_LOCK + ")");
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime expiresAt = now.plusDays(DAYS);
        var open = features.findByCaseIdAndEndedAtIsNull(caseId);
        if (open.isPresent() && open.get().isActive(now)) {
            // Renewing moves only the expiry: the case keeps its place and the limit does not apply.
            CaseFeature current = open.get();
            return toResponse(writer.renew(actor, current, grant(caseId, actor, reason, current.getFeaturedAt(),
                    now, expiresAt), now));
        }
        List<CaseFeature> live = features.findLive(now);
        if (live.size() >= MAX_ACTIVE) {
            throw new ConflictException("All " + MAX_ACTIVE + " featured slots are taken by " + holders(live)
                    + ". Unfeature one first.");
        }
        // An expired grant is still open until replaced; end it so the case has one open grant.
        open.ifPresent(expired -> {
            expired.end(now);
            features.saveAndFlush(expired);
        });
        return toResponse(writer.grant(actor, grant(caseId, actor, reason, now, now, expiresAt)));
    }

    @Override
    @Transactional
    @RequiresSuperAdmin
    public void unfeature(String actorEmail, Long caseId) {
        AuditActor actor = auditActor(actorLookup.byEmail(actorEmail));
        cases.findByIdForUpdate(caseId).orElseThrow(() -> new NotFoundException(CASE_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now(clock);
        CaseFeature current = features.findByCaseIdAndEndedAtIsNull(caseId).filter(f -> f.isActive(now))
                .orElseThrow(() -> new ConflictException("Case is not featured"));
        writer.end(actor, current, now);
    }

    static CaseFeatureResponse toResponse(CaseFeature f) {
        return new CaseFeatureResponse(f.getId(), f.getReason(), f.getFeaturedBy(), f.getFeaturedAt(),
                f.getExpiresAt());
    }

    private String holders(List<CaseFeature> live) {
        Map<Long, String> names = cases.findAllById(live.stream().map(CaseFeature::getCaseId).toList()).stream()
                .collect(Collectors.toMap(CaseRecord::getId, CaseRecord::getFullName));
        return live.stream().map(f -> names.get(f.getCaseId()) + " (case " + f.getCaseId() + ")")
                .collect(Collectors.joining(", "));
    }

    private static CaseFeature grant(Long caseId, AuditActor actor, String reason, LocalDateTime featuredAt,
                                     LocalDateTime now, LocalDateTime expiresAt) {
        return CaseFeature.builder().caseId(caseId).featuredBy(actor.id()).reason(reason).featuredAt(featuredAt)
                .grantedAt(now).expiresAt(expiresAt).build();
    }

    private static AuditActor auditActor(ActorView actor) {
        return AuditActor.user(actor.userId(), switch (actor.role()) {
            case REGISTERED_USER -> AuditActorRole.REGISTERED_USER;
            case MODERATOR -> AuditActorRole.MODERATOR;
            case SUPER_ADMIN -> AuditActorRole.SUPER_ADMIN;
        });
    }
}
