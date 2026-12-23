package com.souldealers.lastseen.modules.community.internal;

import com.souldealers.lastseen.modules.community.internal.model.Sighting;
import com.souldealers.lastseen.shared.audit.AuditAction;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditMetadata;
import com.souldealers.lastseen.shared.audit.AuditRecorder;
import com.souldealers.lastseen.shared.audit.AuditSightingVerdict;
import com.souldealers.lastseen.shared.audit.AuditedOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Appends the audit event of a sighting change in the caller's transaction. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class SightingAuditWriter {
    private final AuditRecorder auditRecorder;

    @AuditedOperation(AuditAction.SIGHTING_MARKED)
    void marked(AuditActor actor, Sighting sighting) {
        auditRecorder.record(actor, AuditAction.SIGHTING_MARKED, sighting.getId(),
                AuditMetadata.of(AuditAction.SIGHTING_MARKED).put("caseId", sighting.getCaseId())
                        .put("verdict", AuditSightingVerdict.valueOf(sighting.getVerdict().name())).build());
    }

    @AuditedOperation(AuditAction.SIGHTING_AREAS_SET)
    void areasSet(AuditActor actor, long caseId, boolean hidden) {
        auditRecorder.record(actor, AuditAction.SIGHTING_AREAS_SET, caseId,
                AuditMetadata.of(AuditAction.SIGHTING_AREAS_SET).put("areasHidden", hidden).build());
    }
}
