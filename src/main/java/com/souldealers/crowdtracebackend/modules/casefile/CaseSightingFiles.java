package com.souldealers.crowdtracebackend.modules.casefile;

import java.util.List;

/** Sighting photos of a case. They are private evidence and never reach the public case or its photo endpoint. */
public interface CaseSightingFiles {
    /**
     * Attaches the uploader's own unattached SIGHTING_PHOTO files to the case without bumping its version. Another
     * user's, attached or deleted file is not found; a file of another purpose is invalid.
     */
    void attach(long caseId, long uploaderId, List<Long> fileIds);

    /** A live sighting photo of that case, else not found. Reviewer lifetime, inline. */
    SignedFileUrl familyPhotoUrl(long caseId, long fileId);
}
