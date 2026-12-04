package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.shared.audit.AuditActorRole;
import com.souldealers.crowdtracebackend.shared.audit.AuditEventView;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * An audit event with its actor's email ({@code null} for the system actor) and, for a {@code USER} target, that
 * account's email.
 */
public record AdminAuditEventResponse(long id, LocalDateTime occurredAt, Long actorId, String actorEmail,
                                      AuditActorRole actorRole, String action, String targetType, long targetId,
                                      String targetEmail, Map<String, Object> metadata, String correlationId,
                                      Long correctedBy) {

    static AdminAuditEventResponse of(AuditEventView event, String actorEmail, String targetEmail) {
        return new AdminAuditEventResponse(event.id(), event.occurredAt(), event.actorId(), actorEmail,
                event.actorRole(), event.action(), event.targetType(), event.targetId(), targetEmail, event.metadata(),
                event.correlationId(), event.correctedBy());
    }
}
