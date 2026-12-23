package com.souldealers.lastseen.modules.casefile;

import java.time.LocalDateTime;

/** One row of the moderators' list of waiting edits; fullName is the approved name. */
public record CaseEditSummaryResponse(Long id, Long caseId, String fullName, int age, GhanaRegion region,
                                      LocalDateTime submittedAt) {
}
