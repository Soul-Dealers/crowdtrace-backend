package com.souldealers.crowdtracebackend.modules.community;

import java.util.List;

public interface SightingService {

    /**
     * Records a private sighting. Throws NotFoundException for an unknown, never-approved or taken-down case and
     * ConflictException for one no longer missing; ValidationException for bad dates, lengths or photos.
     */
    OwnSightingResponse submit(long caseId, long userId, SubmitSightingRequest request);

    /** The caller's own sightings of the case, newest first. */
    List<OwnSightingResponse> listOwn(long userId, long caseId);
}
