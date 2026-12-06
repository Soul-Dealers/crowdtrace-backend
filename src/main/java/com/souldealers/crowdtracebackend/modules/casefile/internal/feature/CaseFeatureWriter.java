package com.souldealers.crowdtracebackend.modules.casefile.internal.feature;

import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseFeature;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFeatureRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditMetadata;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import com.souldealers.crowdtracebackend.shared.audit.AuditedOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/** Writes feature grants with their audit event. Callers hold the case lock and have checked the rules. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class CaseFeatureWriter {
    private final CaseFeatureRepository features;
    private final AuditRecorder auditRecorder;

    @AuditedOperation(AuditAction.CASE_FEATURED)
    public CaseFeature grant(AuditActor actor, CaseFeature grant) {
        return record(actor, AuditAction.CASE_FEATURED, features.saveAndFlush(grant));
    }

    @AuditedOperation(AuditAction.CASE_FEATURE_RENEWED)
    public CaseFeature renew(AuditActor actor, CaseFeature current, CaseFeature next, LocalDateTime now) {
        current.end(now);
        features.saveAndFlush(current);
        return record(actor, AuditAction.CASE_FEATURE_RENEWED, features.saveAndFlush(next));
    }

    @AuditedOperation(AuditAction.CASE_UNFEATURED)
    public void end(AuditActor actor, CaseFeature current, LocalDateTime now) {
        current.end(now);
        record(actor, AuditAction.CASE_UNFEATURED, features.saveAndFlush(current));
    }

    private CaseFeature record(AuditActor actor, AuditAction action, CaseFeature feature) {
        auditRecorder.record(actor, action, feature.getCaseId(),
                AuditMetadata.of(action).put("featureId", feature.getId()).build());
        return feature;
    }
}
