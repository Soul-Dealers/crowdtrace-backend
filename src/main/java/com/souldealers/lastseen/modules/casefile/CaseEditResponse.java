package com.souldealers.lastseen.modules.casefile;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** A proposed change to an approved case, for its reporter and moderators only. */
public record CaseEditResponse(
        Long id, CaseEditStatus status, String fullName, int age, Gender gender, LocalDate lastSeenDate,
        GhanaRegion region, String lastSeenLocation, String physicalDescription, String clothing,
        String circumstances, String publicContactNumber, List<String> additionalContactNumbers,
        List<Long> photoIds, String note, LocalDateTime submittedAt, Long version) {
}
