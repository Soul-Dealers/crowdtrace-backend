package com.souldealers.lastseen.modules.casefile;

import com.souldealers.lastseen.modules.identity.RequiresModerator;

/**
 * Authorizes file downloads, then issues short-lived signed URLs. Storage keys never leave the module.
 *
 * @throws com.souldealers.lastseen.shared.FileAccessUnavailableException from the URL methods when the
 *         configured storage cannot sign URLs
 */
public interface CaseFileAccessService {

    /** A live public photo of an approved case; anything else is not found. */
    SignedFileUrl publicPhotoUrl(Long caseId, Long fileId);

    /**
     * Any live file attached to the case, for moderators. Records the grant in the audit log before returning.
     *
     * @param inline sign the link for in-app preview instead of download
     */
    @RequiresModerator
    SignedFileUrl reviewerFileUrl(String actorEmail, Long caseId, Long fileId, boolean inline);

    /** A verification applicant's evidence, for moderators. Records the grant in the audit log before returning. */
    @RequiresModerator
    SignedFileUrl verificationEvidenceUrl(String actorEmail, Long requestId, Long fileId, boolean inline);

    boolean signedAccessAvailable();

    /** Inline link for the reporter to a photo on their own case, public or not, or in its waiting edit. */
    SignedFileUrl ownPhotoUrl(String reporterEmail, Long caseId, Long fileId);
}
