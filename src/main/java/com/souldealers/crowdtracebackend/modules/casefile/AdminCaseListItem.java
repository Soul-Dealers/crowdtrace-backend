package com.souldealers.crowdtracebackend.modules.casefile;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row of the admin case table. Deliberately carries no reporter identity, contact number, free-text
 * details or files: those stay behind the audited case detail.
 */
public record AdminCaseListItem(long id, String fullName, int age, Gender gender, GhanaRegion region,
                                ReviewStatus reviewStatus, CaseStatus caseStatus, boolean priorityMinor,
                                boolean duplicateFlag, LocalDateTime submittedAt, LocalDateTime approvedAt,
                                LocalDateTime resolvedAt, LocalDateTime closedAt, LocalDateTime updatedAt,
                                LocalDate lastSeenDate) {
}
