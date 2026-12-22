package com.souldealers.crowdtracebackend.modules.community;

/** Id-only event published inside the sending transaction; never carries the area, details or sender. */
public record SightingSubmittedEvent(String eventId, long caseId, long sightingId) {

    public static SightingSubmittedEvent of(long caseId, long sightingId) {
        return new SightingSubmittedEvent("sighting:" + sightingId, caseId, sightingId);
    }
}
