package com.souldealers.lastseen.modules.identity;

/** Uploaded verification evidence. Implemented by the module that stores files, which depends on this one. */
public interface VerificationEvidenceFiles {
    /**
     * Checks the file is the user's own live verification-evidence upload and returns its content type. Another
     * user's file is not found; a file uploaded for something else is invalid.
     */
    String requireOwnUpload(long userId, long fileId);
}
