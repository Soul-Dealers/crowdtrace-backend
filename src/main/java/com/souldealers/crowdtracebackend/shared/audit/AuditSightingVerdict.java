package com.souldealers.crowdtracebackend.shared.audit;

/** Sighting verdicts recorded without depending on the community module. A mark is never UNCHECKED. */
public enum AuditSightingVerdict {
    CREDIBLE,
    NOT_CREDIBLE
}
