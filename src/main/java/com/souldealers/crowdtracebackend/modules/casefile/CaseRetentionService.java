package com.souldealers.crowdtracebackend.modules.casefile;

/** CT-032: deletes sensitive case data whose retention window has passed. CT-033 schedules it. */
public interface CaseRetentionService {
    RetentionRunResult deleteExpiredSensitiveData();
}
