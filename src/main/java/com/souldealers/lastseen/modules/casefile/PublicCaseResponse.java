package com.souldealers.lastseen.modules.casefile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Public case view; only public fields from PRD §5.1. {@code photoIds} lists the photos
 * {@code GET /api/public/cases/{caseId}/photos/{fileId}} serves, oldest first.
 * {@code viewCount} is how often the page was opened; see {@link CaseViewService}.
 */
public record PublicCaseResponse(
        Long id, String fullName, int age, Gender gender, LocalDate lastSeenDate, GhanaRegion region,
        String lastSeenLocation, String physicalDescription, String clothing, String circumstances,
        CaseStatus caseStatus, String closingStatement, String publicContactNumber, List<String> additionalContactNumbers,
        LocalDateTime approvedAt, LocalDateTime resolvedAt, CasePresentation presentation,
        List<Long> photoIds, long viewCount) {}
