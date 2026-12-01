package com.souldealers.crowdtracebackend.modules.casefile;

/** CT-032: deletes sensitive case data whose retention window has passed. CT-033 schedules and previews it. */
public interface CaseRetentionService {
    /**
     * Cleans every due case and removes deleted report objects, filling {@code counts} as it goes. Runs under the
     * caller's correlation id; the caller owns the run identity.
     */
    void deleteExpiredSensitiveData(RetentionRunCounts counts);

    /** Lists what is due now, without locking or writing anything. */
    RetentionPreview preview();
}
