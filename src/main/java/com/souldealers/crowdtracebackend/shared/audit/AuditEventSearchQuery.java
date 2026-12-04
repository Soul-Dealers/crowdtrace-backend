package com.souldealers.crowdtracebackend.shared.audit;

import com.souldealers.crowdtracebackend.shared.ValidationException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Filters for the Super Admin audit search, combined with AND. {@code systemActor} matches events with no user
 * actor. {@code anyOfTargets} matches an event whose target is any of the listed ones (a case and its files).
 * {@code from} is inclusive, {@code to} exclusive.
 */
public record AuditEventSearchQuery(Set<String> actions, Long actorId, boolean systemActor,
                                   Set<AuditActorRole> actorRoles, String targetType, Long targetId,
                                   List<AuditTargetRef> anyOfTargets, Long eventId, LocalDateTime from,
                                   LocalDateTime to) {
    public AuditEventSearchQuery {
        actions = actions == null ? Set.of() : Set.copyOf(actions);
        actorRoles = actorRoles == null ? Set.of() : Set.copyOf(actorRoles);
        anyOfTargets = anyOfTargets == null ? List.of() : List.copyOf(anyOfTargets);
        targetType = targetType == null || targetType.isBlank() ? null : targetType.strip();
        if (targetId != null && targetType == null) {
            throw new ValidationException("targetId needs targetType");
        }
        if (actorId != null && systemActor) {
            throw new ValidationException("an event has either a user actor or the system actor");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ValidationException("from must not be after to");
        }
    }
}
