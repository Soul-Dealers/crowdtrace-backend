package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import java.time.LocalDateTime;

/** A case whose clock is at or before its cutoff has outlived its retention window. */
public record RetentionCutoffs(LocalDateTime resolvedBefore, LocalDateTime takenDownBefore,
                               LocalDateTime rejectedBefore) {
    public static RetentionCutoffs at(LocalDateTime now) {
        return new RetentionCutoffs(now.minusMonths(12), now.minusMonths(12), now.minusDays(7));
    }
}
