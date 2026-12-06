package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.casefile.SignedFileUrl;

import com.souldealers.crowdtracebackend.shared.CursorResponse;

import java.util.List;

/**
 * Reading and marking the sightings of a case. Every method resolves the actor from the email and answers 404
 * (NotFoundException) unless the actor may act as {@code as} on that case: the case's reporter for FAMILY, a
 * moderator or super admin for MODERATOR.
 */
public interface SightingReviewService {

    /** Unchecked first, then newest. Frozen cases can still be read. */
    List<SightingDetailResponse> listForCase(String actorEmail, long caseId, Reviewer as);

    /**
     * The latest mark wins and is audited. ConflictException when the case is no longer missing;
     * ValidationException for UNCHECKED or a missing or overlong public area.
     */
    SightingDetailResponse mark(String actorEmail, long caseId, long sightingId, MarkSightingRequest request,
                                Reviewer as);

    /** Audited. ConflictException when the case is no longer missing. */
    void setAreasHidden(String actorEmail, long caseId, boolean hidden, Reviewer as);

    boolean areasHidden(long caseId);

    /** The setting for the actor to read; frozen cases stay readable. */
    boolean areasHidden(String actorEmail, long caseId, Reviewer as);

    /**
     * Unchecked sightings of open cases for moderators, oldest first; size 1-50. Callers must be moderators
     * (the casefile lookup enforces it).
     */
    CursorResponse<SightingQueueItem> queue(String cursor, int size);

    /** NotFoundException unless that file is a photo of that sighting of the case and the actor may act as {@code as}. */
    void requireSightingPhoto(String actorEmail, long caseId, long sightingId, long fileId, Reviewer as);

    /** A signed inline link to a photo of that sighting, else NotFoundException. */
    SignedFileUrl photoUrl(String actorEmail, long caseId, long sightingId, long fileId, Reviewer as);
}
