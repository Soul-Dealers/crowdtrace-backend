package com.souldealers.lastseen.modules.casefile.internal.lifecycle;

import com.souldealers.lastseen.shared.audit.AuditAction;
import com.souldealers.lastseen.shared.audit.AuditActor;
import com.souldealers.lastseen.shared.audit.AuditMetadata;
import com.souldealers.lastseen.shared.audit.AuditRecorder;
import com.souldealers.lastseen.shared.audit.AuditedOperation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LivePhotoAuditor {
    private final AuditRecorder auditRecorder;

    @Transactional(propagation = Propagation.MANDATORY)
    @AuditedOperation(AuditAction.CASE_PHOTO_ADDED)
    public long recordPhotoAdded(AuditActor actor, long caseId, long fileId) {
        return auditRecorder.record(actor, AuditAction.CASE_PHOTO_ADDED, caseId,
                AuditMetadata.of(AuditAction.CASE_PHOTO_ADDED).put("fileId", fileId).build());
    }
}
