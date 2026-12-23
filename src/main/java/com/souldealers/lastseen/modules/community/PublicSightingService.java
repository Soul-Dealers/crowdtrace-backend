package com.souldealers.lastseen.modules.community;

public interface PublicSightingService {
    /** Credible sightings of a public case; throws NotFoundException when the case is not public. */
    PublicSightingsResponse forCase(long caseId);
}
