package com.souldealers.lastseen.modules.community;

import com.souldealers.lastseen.modules.casefile.GhanaRegion;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** An unchecked sighting in the moderator queue. Never names who sent it. */
public record SightingQueueItem(long id, long caseId, String caseFullName, LocalDate seenOn, GhanaRegion region,
                                String area, LocalDateTime createdAt) {
}
