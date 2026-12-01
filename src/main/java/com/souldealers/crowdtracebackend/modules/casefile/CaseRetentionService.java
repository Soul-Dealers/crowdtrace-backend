package com.souldealers.crowdtracebackend.modules.casefile;

/** CT-032: deletes sensitive case data whose retention window has passed. CT-033 schedules and previews it. */
public interface CaseRetentionService {
    RetentionRunResult deleteExpiredSensitiveData();

    /** Lists what is due now, without locking or writing anything. */
    RetentionPreview preview();
}
