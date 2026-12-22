package com.souldealers.crowdtracebackend.shared.audit;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * One stored audit event, read-only. {@code correctedBy} is the id of a later {@code AUDIT_EVENT.CORRECTED}
 * event that targets this one, if any.
 */
public record AuditEventView(long id, LocalDateTime occurredAt, Long actorId, AuditActorRole actorRole,
                             String action, String targetType, long targetId, Map<String, Object> metadata,
                             String correlationId, Long correctedBy) {
    public AuditEventView {
        metadata = Map.copyOf(metadata);
    }
}
