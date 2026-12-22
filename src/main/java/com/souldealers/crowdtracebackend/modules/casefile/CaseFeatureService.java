package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.modules.identity.RequiresSuperAdmin;

/** Super Admins feature approved missing cases on the home page: at most four at once, for seven days. */
public interface CaseFeatureService {
    int MAX_ACTIVE = 4;
    int DAYS = 7;

    /** Features the case, or renews its feature for another seven days if it already has one. */
    @RequiresSuperAdmin
    CaseFeatureResponse feature(String actorEmail, Long caseId, FeatureCaseRequest request);

    @RequiresSuperAdmin
    void unfeature(String actorEmail, Long caseId);
}
