package com.souldealers.lastseen.modules.community;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A sender's view of their own sighting. Never the public area, who checked it, or the result while the family hides
 * sighting areas.
 *
 * @param reason set only for NOT_A_MATCH, when the checker picked one
 */
public record OwnSightingResponse(long id, LocalDate seenOn, String area, OwnSightingState state,
                                  SightingReason reason, LocalDateTime createdAt) {
}
