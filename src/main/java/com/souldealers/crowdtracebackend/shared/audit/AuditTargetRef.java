package com.souldealers.crowdtracebackend.shared.audit;

import java.util.List;

/** A target type and the ids of that type to match, for "any of these targets" audit searches. */
public record AuditTargetRef(String targetType, List<Long> targetIds) {
    public AuditTargetRef {
        targetIds = List.copyOf(targetIds);
    }
}
