package com.souldealers.crowdtracebackend.modules.community;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** A moderator changed the verdict the case's family had set on a sighting. */
public record SightingVerdictOverriddenEvent(String eventId, long caseId, long sightingId) {

    public static SightingVerdictOverriddenEvent of(long caseId, long sightingId, Instant at) {
        return new SightingVerdictOverriddenEvent(
                "sighting-override:" + sightingId + ":" + ChronoUnit.MICROS.between(Instant.EPOCH, at), caseId,
                sightingId);
    }
}
