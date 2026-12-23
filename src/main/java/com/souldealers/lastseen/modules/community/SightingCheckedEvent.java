package com.souldealers.lastseen.modules.community;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** A sighting was checked, or the result its sender may see changed. */
public record SightingCheckedEvent(String eventId, long caseId, long senderId) {

    public static SightingCheckedEvent of(long caseId, long sightingId, long senderId, Instant at) {
        return new SightingCheckedEvent(
                "sighting-checked:" + sightingId + ":" + ChronoUnit.MICROS.between(Instant.EPOCH, at), caseId,
                senderId);
    }
}
