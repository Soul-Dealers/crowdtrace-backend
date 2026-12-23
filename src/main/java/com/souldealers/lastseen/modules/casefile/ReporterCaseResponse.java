package com.souldealers.lastseen.modules.casefile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Reporter-owned detail view, including their sensitive input; visibility follows PRD §5.1.
 * edit is the latest change to the approved case while it waits or when it was not accepted, otherwise null. */
public record ReporterCaseResponse(
        Long id, String fullName, int age, Gender gender, LocalDate lastSeenDate, GhanaRegion region,
        String lastSeenLocation, String physicalDescription, String clothing, String circumstances,
        String publicContactNumber, List<String> additionalContactNumbers, ReviewStatus reviewStatus, CaseStatus caseStatus,
        String closingStatement, LocalDateTime submittedAt, LocalDateTime approvedAt,
        SensitiveDetailsResponse sensitiveDetails, Long version, LocalDateTime resolvedAt, LocalDateTime closedAt,
        List<Long> photoIds, CaseEditResponse edit) {}
