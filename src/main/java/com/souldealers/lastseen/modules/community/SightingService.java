package com.souldealers.lastseen.modules.community;

import java.util.List;

public interface SightingService {

    /**
     * Records a private sighting. Throws NotFoundException for an unknown, never-approved or taken-down case and
     * ConflictException for one no longer missing; ValidationException for bad dates, lengths or photos.
     */
    OwnSightingResponse submit(long caseId, long userId, SubmitSightingRequest request);

    /** The caller's own sightings of the case, newest first. */
    List<OwnSightingResponse> listOwn(long userId, long caseId);

    /**
     * The caller's sightings across cases, newest first; size 1-50. Cases no longer public are left out, so a page can
     * be short or empty while hasNext is true.
     */
    OwnSightingsResponse listAllOwn(long userId, String cursor, int size);
}
