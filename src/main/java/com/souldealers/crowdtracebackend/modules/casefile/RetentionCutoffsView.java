package com.souldealers.crowdtracebackend.modules.casefile;

import java.time.LocalDateTime;

/** The retention cutoffs a preview was computed with. */
public record RetentionCutoffsView(LocalDateTime resolvedBefore, LocalDateTime takenDownBefore,
                                   LocalDateTime rejectedBefore) {
}
