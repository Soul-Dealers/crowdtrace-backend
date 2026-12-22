package com.souldealers.crowdtracebackend.modules.casefile;

import java.time.LocalDateTime;

/**
 * A case the next retention run would clean. {@code dueSince} is the timestamp that started its window; ids and
 * counts only, never case content.
 */
public record RetentionDueCase(long caseId, RetentionReason reason, LocalDateTime dueSince, boolean hasDetails,
                               int reportFiles) {
}
